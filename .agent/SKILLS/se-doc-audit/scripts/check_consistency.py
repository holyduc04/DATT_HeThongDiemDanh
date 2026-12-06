#!/usr/bin/env python3
"""Kiểm tra nhất quán Sequence <-> Class trong tài liệu Mermaid (.md/.mmd).

Phát hiện:
  XA-2   lifeline không có lớp trong classDiagram
  XA-2   message gọi hàm không tồn tại trong lớp nhận
  SD-B1  message (không phải từ Actor, không phải return) không phải chữ ký hàm
  SD-B2  message trả về (nét đứt) để trống
  CD-B1  thuộc tính public hoặc thiếu visibility
  CD-B2  thuộc tính/hàm thiếu kiểu dữ liệu

Dùng:  python check_consistency.py <file-or-dir> [...]
Thoát với mã 1 nếu có phát hiện (để dùng trong CI).
Chỉ kiểm tra được phần máy đọc được; vẫn phải audit thủ công theo references/.
"""
import re
import sys
from pathlib import Path

BLOCK = re.compile(r"```mermaid\s*\n(.*?)```", re.S)
ARROW = re.compile(r"^\s*(\w+)\s*(-->>|->>|-->|->|--x|-x|--\)|-\))\s*[+-]?\s*(\w+)\s*:\s*(.*?)\s*$")
PART = re.compile(r"^\s*(participant|actor)\s+(\w+)(?:\s+as\s+(.+?))?\s*$")
METHOD = re.compile(r"^\s*([A-Za-z_]\w*)\s*\(")


def norm(s):
    return re.sub(r"\W+", "", s).lower()


def read_blocks(paths):
    files = []
    for p in map(Path, paths):
        files += sorted(p.rglob("*.md")) + sorted(p.rglob("*.mmd")) if p.is_dir() else [p]
    for f in files:
        text = f.read_text(encoding="utf-8")
        blocks = BLOCK.findall(text) if f.suffix == ".md" else [text]
        for i, b in enumerate(blocks, 1):
            yield f.name, i, b


def parse_class(body, findings, where):
    classes = {}  # name -> set(methods)
    cur = None
    for line in body.splitlines()[1:]:
        s = line.strip()
        m = re.match(r"class\s+(\w+)\s*(\{)?\s*$", s)
        if m:
            cur = m.group(1)
            classes.setdefault(cur, set())
            if not m.group(2):
                cur = None
            continue
        if s == "}":
            cur = None
            continue
        m2 = re.match(r"(\w+)\s*:\s*(.+)$", s)  # Name : member
        owner, member = (cur, s) if cur else ((m2.group(1), m2.group(2)) if m2 else (None, None))
        if not owner or not member or "--" in member or ".." in member:
            continue
        classes.setdefault(owner, set())
        if "(" in member:
            name = METHOD.match(member.lstrip("+-#~ "))
            if name:
                classes[owner].add(name.group(1))
                rest = member[member.rfind(")") + 1:].strip(" :")
                if not rest:
                    findings.append(("Nhẹ", "CD-B2", where, f"{owner}: hàm '{member}' thiếu kiểu trả về"))
        else:
            if member[:1] == "+":
                findings.append(("Nhẹ", "CD-B1", where, f"{owner}: thuộc tính '{member}' để public (+), nên là - hoặc #"))
            elif member[:1] not in "-#~":
                findings.append(("Nhẹ", "CD-B1", where, f"{owner}: thuộc tính '{member}' thiếu visibility"))
            core = member.lstrip("+-#~ ")
            if ":" not in core and len(core.split()) < 2:
                findings.append(("Nhẹ", "CD-B2", where, f"{owner}: thuộc tính '{member}' thiếu kiểu dữ liệu"))
    return classes


def check_sequence(body, classes, findings, where):
    parts = {}  # id -> (label, is_actor)
    class_by_norm = {norm(c): c for c in classes}
    for line in body.splitlines()[1:]:
        m = PART.match(line)
        if m:
            parts[m.group(2)] = (m.group(3) or m.group(2), m.group(1) == "actor")

    def resolve(pid):
        label, _ = parts.get(pid, (pid, False))
        return class_by_norm.get(norm(pid)) or class_by_norm.get(norm(label))

    if classes:
        for pid, (label, is_actor) in parts.items():
            if not is_actor and not resolve(pid):
                findings.append(("Nghiêm trọng", "XA-2", where, f"lifeline '{label}' không có lớp trong class diagram"))
    for line in body.splitlines():
        m = ARROW.match(line)
        if not m:
            continue
        src, arrow, dst, text = m.groups()
        if arrow.startswith("--"):  # return/dashed
            if not text:
                findings.append(("Nhẹ", "SD-B2", where, f"message trả về {src}→{dst} để trống, nên ghi 'return <giá trị>'"))
            continue
        if parts.get(src, ("", False))[1]:  # từ Actor: hành động người dùng
            continue
        mm = METHOD.match(text)
        if not mm:
            findings.append(("Nhẹ", "SD-B1", where, f"{src}→{dst}: '{text}' không phải chữ ký hàm"))
            continue
        cls = resolve(dst)
        if classes and cls and mm.group(1) not in classes[cls]:
            findings.append(("Nghiêm trọng", "XA-2", where, f"{mm.group(1)}() chưa có trong lớp {cls}"))


def main(argv):
    if not argv:
        print(__doc__)
        return 2
    seqs, clss, findings = [], [], []
    for fname, i, body in read_blocks(argv):
        kind = body.lstrip().split("\n", 1)[0].strip()
        if kind.startswith("classDiagram"):
            clss.append((f"{fname} #{i}", body))
        elif kind.startswith("sequenceDiagram"):
            seqs.append((f"{fname} #{i}", body))
    classes = {}
    for where, body in clss:
        for k, v in parse_class(body, findings, where).items():
            classes.setdefault(k, set()).update(v)
    if seqs and not classes:
        print("Lưu ý: không có classDiagram Mermaid, bỏ qua kiểm tra XA-2.\n")
    for where, body in seqs:
        check_sequence(body, classes, findings, where)
    order = {"Nghiêm trọng": 0, "Trung bình": 1, "Nhẹ": 2}
    findings.sort(key=lambda f: order[f[0]])
    print(f"Đã đọc {len(seqs)} sequence, {len(clss)} class diagram, {len(classes)} lớp.\n")
    if not findings:
        print("Không có phát hiện tự động (vẫn cần audit thủ công).")
        return 0
    print("| Mức độ | Mã mục | Vị trí | Vấn đề |\n|---|---|---|---|")
    for sev, code, where, msg in findings:
        print(f"| {sev} | {code} | {where} | {msg} |")
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
