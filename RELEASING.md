# Releasing JetOverlay

JetOverlay is published through [JitPack](https://jitpack.io/#YazanAesmael/JetOverlay), which builds the library from this repository when someone asks for a version. There is no GitHub Actions step: JitPack runs `./gradlew publishToMavenLocal` itself.

## How the build is set up for JitPack

- [`jitpack.yml`](jitpack.yml) pins JDK 21, the JDK the project is built with.
- The library applies the plugin as `id("maven-publish")` and registers a `release` publication with the artifact id `jetoverlay`, plus the `android { publishing { singleVariant("release") } }` block (`jetoverlay/build.gradle.kts`). Keep that form: JitPack adds a second `maven-publish` otherwise, and the backtick form `` `maven-publish` `` breaks its build.
- The version comes from [`version.properties`](version.properties), read by the root `build.gradle.kts`.
- Users depend on `com.github.YazanAesmael:JetOverlay:<version>`.

## Steps

1. **Prepare the release in a pull request.** Bump `version.properties` (`VERSION_MAJOR`, `VERSION_MINOR`, `VERSION_PATCH`, `VERSION_CODE`), the install line in the README, and turn the newest CHANGELOG heading into the version and date. Call out behaviour changes and anything that is not compatible.
2. **Merge it**, and note the merge commit's hash.
3. **Build that exact commit on JitPack before tagging.** Ask for the POM by the commit's first ten characters, for example `abcdef1234`:

   ```bash
   curl -s -o /dev/null -w "%{http_code}\n" https://jitpack.io/com/github/YazanAesmael/JetOverlay/abcdef1234/JetOverlay-abcdef1234.pom
   curl -s https://jitpack.io/com/github/YazanAesmael/JetOverlay/abcdef1234/build.log | grep -E "BUILD (SUCCESSFUL|FAILED)"
   ```

   The first request starts the build and can take a few minutes; repeat it until it answers 200, or ask `https://jitpack.io/api/builds/com.github.YazanAesmael/JetOverlay/abcdef1234` until its `status` is `ok`. The log must say `BUILD SUCCESSFUL`. Download `JetOverlay-abcdef1234.aar` from the same folder and check that it contains the classes you expect.
4. **Only then tag that commit:**

   ```bash
   git tag -a 2.0.0 -m 2.0.0 <merge-commit>
   git push origin 2.0.0
   ```

   Tags have no `v` prefix. Pushing the tag starts the [release workflow](.github/workflows/publish-release.yml): it runs `./gradlew check`, builds the demo app signed with the demo key, and creates the GitHub release with `jetoverlay-demo-2.0.0.apk` attached. When it has finished, replace the generated notes with the version's CHANGELOG section:

   ```bash
   gh release edit 2.0.0 --notes-file <notes>
   ```

   The workflow needs the repository secrets `DEMO_KEYSTORE_BASE64`, `DEMO_KEYSTORE_PASSWORD` and `DEMO_KEY_ALIAS` (the keystore, base64-encoded, its password and the key's alias). Without them it stops before creating the release; add them and re-run the workflow.
5. **Check the tag on JitPack** the same way, with `2.0.0` in place of the hash, and try the install line from the README in an empty project.

## If the JitPack build fails

Do not tag. JitPack keeps a failed build for each version name, so a tag it could not build stays broken for good, even if the tag is moved later; the version number is then lost. Read `build.log`, fix the problem in a pull request, and start again from step 3 with the new merge commit.
