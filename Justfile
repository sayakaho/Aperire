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

# 运行 Detekt + Compose 静态代码分析 (增量基线模式)
detekt:
    ./gradlew detekt

# 对指定目录或文件运行 Detekt (支持逗号分隔多个路径，相对于项目根目录)
detekt-path target:
    ./gradlew detekt -PdetektTarget="{{target}}"

# 仅对当前 Git 改动/新增的 Kotlin 文件运行 Detekt
detekt-diff:
    #!/usr/bin/env bash
    set -euo pipefail
    files="$(
        {
            git diff --name-only --diff-filter=ACMR HEAD -- 'app/src/**/*.kt'
            git ls-files --others --exclude-standard -- 'app/src/**/*.kt'
        } | sort -u | paste -sd, -
    )"
    if [ -z "$files" ]; then
        echo "No modified Kotlin files under app/src."
        exit 0
    fi
    echo "Running detekt on: $files"
    ./gradlew detekt -PdetektTarget="$files"

# 运行 Android Lint 检查并输出报告到 stdout (含 NewApi / 三语翻译 / 资源检查)
lint:
    #!/usr/bin/env bash
    set -uo pipefail
    ./gradlew lintDebug
    status=$?
    report="app/build/reports/lint-results-debug.txt"
    if [ -f "$report" ]; then
        cat "$report"
    fi
    exit $status

# 使用运行中的 Android Studio 对指定文件执行 IDE 级静态分析 (单文件快速替代全量 lintDebug)
analyze-file path:
    android studio analyze-file --project="$(pwd)" "{{path}}"

# 使用运行中的 Android Studio 对当前 Git 改动/新增的 Kotlin/Java/XML 文件逐个执行静态分析
analyze-diff:
    #!/usr/bin/env bash
    set -euo pipefail
    files="$(
        {
            git diff --name-only --diff-filter=ACMR HEAD -- 'app/src/**/*.kt' 'app/src/**/*.java' 'app/src/**/*.xml'
            git ls-files --others --exclude-standard -- 'app/src/**/*.kt' 'app/src/**/*.java' 'app/src/**/*.xml'
        } | sort -u
    )"
    if [ -z "$files" ]; then
        echo "No modified Kotlin/Java/XML files under app/src."
        exit 0
    fi
    project_dir="$(pwd)"
    while IFS= read -r file; do
        [ -z "$file" ] && continue
        android studio analyze-file --project="$project_dir" "$file"
    done <<< "$files"

# 完整命令行静态诊断 (编译 + Detekt + Android Lint)
static-check:
    #!/usr/bin/env bash
    set -uo pipefail
    ./gradlew compileDebugKotlin detekt lintDebug --continue
    status=$?
    report="app/build/reports/lint-results-debug.txt"
    if [ -f "$report" ]; then
        cat "$report"
    fi
    exit $status

# 运行 Web 阅读器 TypeScript 单元测试 (~50ms)
test-web:
    bun test --cwd web-reader

# 运行全部 Kotlin 单元测试 (~3-5s)
test:
    ./gradlew testDebugUnitTest

# 运行指定 Kotlin 单元测试类或方法 (例: just test-class TxtParserTest)
test-class name:
    ./gradlew testDebugUnitTest --tests "*{{name}}*"

# 一键编译 Web 资源并打包完整 Debug APK
build: build-web
    ./gradlew assembleDebug

# 一键编译 Web 资源、安装 Debug APK 并唤起应用 (保证真机永远运行最新 Web 资源)
run: build-web
    ./gradlew installDebug
    adb shell am start -n com.dollchestra.aperire.debug/com.dollchestra.aperire.MainActivity

# 列出所有 git worktree
wt-ls:
    git worktree list

# 创建独立 worktree 并同步本地忽略配置 (默认分支 wt/<name>，可指定第二参数覆盖)
wt name branch="":
    #!/usr/bin/env bash
    set -euo pipefail
    MAIN_ROOT="$(git worktree list --porcelain | awk '/^worktree /{print substr($0, 10); exit}')"
    TARGET="$(dirname "$MAIN_ROOT")/$(basename "$MAIN_ROOT")-wt-{{name}}"
    BRANCH="{{branch}}"
    BRANCH="${BRANCH:-wt/{{name}}}"
    if git show-ref --verify --quiet "refs/heads/$BRANCH"; then
        git worktree add "$TARGET" "$BRANCH"
    else
        git worktree add -b "$BRANCH" "$TARGET"
    fi
    just wt-sync "$TARGET"
    echo "Worktree ready: $TARGET ($BRANCH)"

# 将主仓库的本地忽略配置软链接到指定 worktree (默认当前目录)
wt-sync target=".":
    #!/usr/bin/env bash
    set -euo pipefail
    MAIN_ROOT="$(git worktree list --porcelain | awk '/^worktree /{print substr($0, 10); exit}')"
    TARGET="$(cd "{{target}}" && pwd)"
    if [ "$TARGET" = "$MAIN_ROOT" ]; then
        echo "Already in main worktree: $MAIN_ROOT"
        exit 0
    fi
    for rel in local.properties keystore.properties .claude/settings.local.json web-reader/node_modules docs; do
        src="$MAIN_ROOT/$rel"
        dst="$TARGET/$rel"
        if [ -e "$src" ] && [ ! -e "$dst" ] && [ ! -L "$dst" ]; then
            mkdir -p "$(dirname "$dst")"
            ln -s "$src" "$dst"
        fi
    done
    # 复制 Web Reader 打包产物而非软链接，防止 worktree 内执行 build-web 覆盖主仓库
    bridge_rel="app/src/main/assets/reader/reader-bridge.js"
    if [ -f "$MAIN_ROOT/$bridge_rel" ] && [ ! -e "$TARGET/$bridge_rel" ]; then
        mkdir -p "$(dirname "$TARGET/$bridge_rel")"
        cp "$MAIN_ROOT/$bridge_rel" "$TARGET/$bridge_rel"
    fi

# 安全移除指定 worktree，并在分支已合并时顺带删除分支
wt-rm name:
    #!/usr/bin/env bash
    set -euo pipefail
    MAIN_ROOT="$(git worktree list --porcelain | awk '/^worktree /{print substr($0, 10); exit}')"
    TARGET="$(dirname "$MAIN_ROOT")/$(basename "$MAIN_ROOT")-wt-{{name}}"
    BRANCH="$(git -C "$TARGET" branch --show-current 2>/dev/null || true)"
    git worktree remove "$TARGET"
    if [ -n "$BRANCH" ]; then
        git branch -d "$BRANCH" 2>/dev/null || true
    fi
