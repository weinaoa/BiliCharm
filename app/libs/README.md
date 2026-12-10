# 编译接口

`libxposed-api-102.0.0.jar` 是官方 Maven Central `io.github.libxposed:api:102.0.0` AAR 的 `classes.jar`，`compileOnly`，不打入 APK。

- AAR: https://repo.maven.apache.org/maven2/io/github/libxposed/api/102.0.0/api-102.0.0.aar
- AAR SHA-256: `423484a6e1807e7a423c4b88fcd8176d104318259d91791877fed88fe91479d0`
- Sources SHA-256: `c4a5761c2409f411ca0f67983a687fbd9dd9a76250d7a68ab7cb2950c820444e`
- classes.jar SHA-256: `a515dd7a53cd7a47c05e101dff77d61acb3091a97b20a885b9ea3494412db985`
- 许可正文见 [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)。

现代入口配置位于 `app/src/main/resources/META-INF/xposed/`。本项目不用反射调用框架 API，也不保留旧 API 82 兼容入口。
