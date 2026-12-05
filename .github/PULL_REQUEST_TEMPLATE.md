## Summary

<!-- Briefly describe what this PR changes and why. -->

## Type of Change

- [ ] Bug fix (`fix`)
- [ ] New feature (`feat`)
- [ ] Refactor / performance improvement (`refactor` / `perf`)
- [ ] Documentation / build / CI (`docs` / `chore` / `ci`)

## Verification

- [ ] `./gradlew compileDebugKotlin` (Kotlin compilation)
- [ ] `./gradlew detektDiff` / `./gradlew lintDebug` (static checks)
- [ ] `./gradlew testDebugUnitTest` or targeted `./gradlew testDebugUnitTest --tests "*<Name>*"`
- [ ] `bun run --cwd web-reader typecheck`, `bun test --cwd web-reader`, and `bun run --cwd web-reader build` (if `web-reader/` was modified)
- [ ] User-facing strings synced across `values/`, `values-zh-rCN/`, and `values-ja/` (if UI copy changed)

## Related Issues

<!-- e.g. Closes #123 -->
