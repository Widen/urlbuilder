# Build and release

## Build

Install the tools, then run the tests on Java 8 and Java 21:

```sh
mise install
./gradlew check
```

`mise.toml` installs Corretto 21, which runs Gradle. The build compiles with a Java 8 toolchain, so the JAR runs on Java
8 and later. `test` runs the tests on Java 8, and `testOnJava21` runs them on Java 21. Gradle downloads a missing JDK.

Dependencies resolve from Maven Central, so building and testing need no credentials. `gradle.properties` holds the
version.

The tests tagged `live` send URLs to real S3 buckets and a CloudFront distribution, so `check` leaves them out. Run them
with AWS credentials:

```sh
aws-vault exec dev -- mise run live-test
```

`./gradlew publishToMavenLocal` installs the JAR, with its sources and Javadoc JARs, in `~/.m2/repository`. It signs
the JARs when the signing properties in the next section are set, and requires those properties for a version without
`-SNAPSHOT`.

## Release

A maintainer releases to Maven Central by hand through the [Central Portal](https://central.sonatype.com/), under the
verified `com.widen` namespace. The upload needs four Gradle project properties: the Portal user token as
`mavenCentralUsername` and `mavenCentralPassword`, and the ASCII-armored signing key and its passphrase as
`signingInMemoryKey` and `signingInMemoryKeyPassword`.

Widen keeps the token and the key in 1Password. drydock's `maven-central` profile reads them for each release and passes
them to Gradle, so they never reach a file; see its
[docs](https://github.com/Widen/dam-drydock-plugin/blob/main/docs/maven-central.md). Set it up once:

```sh
drydock profiles enable maven-central
drydock update
```

Release a version with the `release:` mise tasks, which `mise tasks` lists:

1. In a pull request, set the release version, replace `Unreleased` with the release date in `CHANGELOG.md`, and merge
   it. A release version is `MAJOR.MINOR.PATCH`, optionally followed by a pre-release suffix of `-alpha`, `-beta`, or
   `-rc` with an optional number, such as `3.0.0-rc.1`.

   ```sh
   mise run release:version 3.0.0
   ```

2. Tag the merge commit and push the tag. The tag is the version with a `v` prefix, such as `v3.0.0`. `release:tag`
   fetches `origin`, reads the version on `origin/master`, and refuses a `-SNAPSHOT` version or a tag that `origin`
   already has. After tagging, open the pull request that sets the next `-SNAPSHOT` version, so `master` holds a release
   version only briefly and nothing merged later joins the release.

   ```sh
   mise run release:tag
   mise run release:version 3.1.0-SNAPSHOT
   ```

3. Test the tag and upload the artifacts as one deployment. `release:publish` refuses uncommitted changes, checks out
   the tag, runs `./gradlew check`, and runs `maven-central-publish`, which runs `./gradlew publishToMavenCentral` with
   the four properties set. It then checks out your branch again. Without the drydock profile, set the properties
   yourself, such as with `ORG_GRADLE_PROJECT_` environment variables; the task then runs
   `./gradlew publishToMavenCentral` directly.

   ```sh
   mise run release:publish 3.0.0
   ```

4. Open [Deployments](https://central.sonatype.com/publishing/deployments) on the Central Portal. When the deployment
   shows `VALIDATED`, select **Publish**. Central makes the artifacts available 10 to 30 minutes later. If validation
   fails, the deployment lists its errors. Select **Drop**, merge a fix, move the tag to the fixed commit with
   `git tag -f` and `git push --force origin v3.0.0`, and run `release:publish` again. Central has published nothing
   yet, so the version is still free.
