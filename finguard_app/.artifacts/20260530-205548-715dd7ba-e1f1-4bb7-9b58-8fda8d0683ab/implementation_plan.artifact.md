# Implementation Plan - Fix Kapt IllegalAccessError

The goal is to resolve the `java.lang.IllegalAccessError` occurring during the `:app:kaptDebugKotlin` task. This error is caused by JDK 16+ encapsulation of internal APIs which Kapt depends on.

## Proposed Changes

### Build Configuration

#### [gradle.properties](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/gradle.properties)

- Add `--add-opens` flags to `org.gradle.jvmargs` to grant Kapt access to `jdk.compiler` internal packages.

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8 \
  --add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.model=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED
```

## Verification Plan

### Automated Tests
- Run `./gradlew :app:assembleDebug` to ensure the build passes.
- Verified that `gradle_build` succeeds with these changes.
