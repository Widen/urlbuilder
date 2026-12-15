# Remove the AWS SDK test dependency

## Intent

The tests depend on `com.amazonaws:aws-java-sdk-s3:1.12.797`, the last release of the AWS SDK for Java v1. The library
never calls it. The SDK is past end of support, and its Jackson 2.17.2 dependency accounts for all 16 open Dependabot
alerts. This change removes it from the build and keeps the checks it provided.

## Goals

- No `com.amazonaws` artifact on any Gradle configuration.
- Every case `S3UrlBuilderAwsSdkTest` checks today is still checked against the SDK's output.
- The live tests still upload their fixture objects and pass.
- The test classes say what was removed, why, and how to add the SDK back to record a new case.

## Non-goals

- No change to `src/main`.
- No new test cases.
- No replacement SDK (v2 or otherwise).

## Approaches

1. **Record the SDK's output (chosen).** Run the SDK once and store its presigned URLs in the test as expected values.
   It costs nothing to maintain. A new case needs the SDK again, which the Javadoc explains how to add.
2. **Port the SDK's SigV2 signer into the test sources.** It keeps a second implementation that can check new cases.
   It adds about 240 lines of copied Apache-2.0 code and a license notice, for a deprecated signing mode that no
   longer changes.

## Design

- `S3UrlBuilderAwsSdkTest` keeps its seven tests and their names. Each becomes a parameterized test whose arguments
  carry the URL the SDK presigned for that case. The URLs were recorded on 2026-12-15 with the same credentials,
  bucket, keys, and options the tests use. SigV2 URLs expire at the fixed `1522540800`. SigV4 URLs keep their
  `X-Amz-Date` and `X-Amz-Expires`, and the builder signs at that time, as it does now.
- `S3UrlBuilderLiveTest.upload` uploads the fixtures with `aws s3api put-object`, run through `ProcessBuilder`, so
  the key list stays in one place (`S3UrlBuilderAwsSdkTest.keys`). `mise.toml` pins the `aws` CLI.
- `gradle/libs.versions.toml` and `build.gradle.kts` drop the SDK entries, and the unused `slf4j-simple` test
  dependency with them.

## Calls left to the builder

- The upload helper's exact error message when `aws` exits non-zero.
