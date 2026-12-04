# Java Runtime Support

## Context

`core-backend` là ứng dụng Spring Boot chạy bằng Maven và đóng gói Docker image. Java 25 là LTS mới nhất được chọn làm runtime mục tiêu vào ngày 2026-11-16.

## Decision

- Dùng Java 25 LTS cho biên dịch và runtime của `core-backend`.
- Dùng Spring Boot 3.5.16 để Spring Framework/ASM hỗ trợ bytecode Java 25.
- Giữ Lombok 1.18.48 và Byte Buddy 1.18.17-jdk5 vì các bản được Spring Boot 3.2.5 quản lý không tương thích đầy đủ với javac/class file Java 25.

## Impact

- `core-backend/pom.xml` phải giữ `java.version=25` và các override tương thích nêu trên.
- `core-backend/Dockerfile` phải dùng Maven/Eclipse Temurin 25.
- Tag builder hợp lệ đã kiểm là `maven:3.9-eclipse-temurin-25`; tag ghép cứng `maven:3.9.9-eclipse-temurin-25` không tồn tại trên Docker Hub. Image runtime `eclipse-temurin:25-jre` build và khởi động được trên local.
- Mọi verification Maven phải bắt đầu bằng `clean` để tránh artifact compiler cũ theo IL-088.
