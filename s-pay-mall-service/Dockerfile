FROM eclipse-temurin:8-jre-jammy
# 使用仍在维护的 Temurin Java 8 运行环境。
ENV TZ=Asia/Shanghai
# 设置容器时区为上海。
COPY target/s-pay-mall-service.jar /app.jar
# 将打包好的 JAR 放到镜像根目录。
ENTRYPOINT ["java", "-jar", "/app.jar"]
# 容器启动时运行商城后端，prod 由 Compose 指定。
