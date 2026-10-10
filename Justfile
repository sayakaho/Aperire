# Aperire 开发任务管理流

# 默认列出所有可用任务
default:
    @just --list

# 检查 Web 阅读器 TypeScript 静态类型 (~0.3s)
check-web:
    bun run --cwd web-reader typecheck

# 编译 Web 阅读器 TypeScript 模块到 Android assets (~30ms)
build-web:
    bun run --cwd web-reader typecheck
    bun build web-reader/src/index.ts --outfile=app/src/main/assets/reader/reader-bridge.js --target=browser --format=iife --minify

# 快速增量编译检查 (~1s)
check:
    ./gradlew compileDebugKotlin

# 运行全部单元测试 (~3-5s)
test:
    ./gradlew testDebugUnitTest

# 运行指定单元测试类或方法 (例: just test-class TxtParserTest)
test-class name:
    ./gradlew testDebugUnitTest --tests "*{{name}}*"

# 构建并安装 Debug APK 到连接设备
install:
    ./gradlew installDebug

# 构建、安装并唤起主界面 (解决热重载失效，全量刷新应用)
run:
    ./gradlew installDebug
    adb shell am start -n com.dollchestra.aperire/.MainActivity

# 查看应用全量依赖树
deps:
    ./gradlew app:dependencies

# 聚焦查看运行时依赖树 (排查版本冲突)
deps-runtime:
    ./gradlew app:dependencies --configuration debugRuntimeClasspath

# 清理构建输出与 KSP 缓存
clean:
    ./gradlew clean
