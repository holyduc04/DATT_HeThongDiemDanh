from pathlib import Path
import re

root = Path('core-backend/src/main/java')
getter = re.compile(r'\b[A-Za-z_]\w*(?:\([^()]*\))?(?:\.[A-Za-z_]\w*(?:\([^()]*\))?)*\.getTenantId\(\)')
builder = re.compile(r'(?m)^[ \t]*\.tenantId\([^\n;]*\)\r?\n')
setter = re.compile(r'(?m)^[ \t]*[^\n;]*\.setTenantId\([^\n;]*\);\r?\n')
field = re.compile(r'(?m)^[ \t]*private Long tenantId;\r?\n')
formula = re.compile(r'(?m)^[ \t]*@org\.hibernate\.annotations\.Formula\("1"\)\r?\n')
counts = [0, 0, 0, 0]

for path in root.rglob('*.java'):
    source = path.read_bytes().decode('utf-8')
    source, n = getter.subn('1L', source)
    counts[0] += n
    source, n = builder.subn('', source)
    counts[1] += n
    source, n = setter.subn('', source)
    counts[2] += n
    source, n = formula.subn('', source)
    source, n = field.subn('', source)
    counts[3] += n
    path.write_bytes(source.encode('utf-8'))

print('getters, builders, setters, fields:', counts)
