# Remove the AWS SDK Test Dependency Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove `com.amazonaws:aws-java-sdk-s3` from the build while keeping every check it provided.

**Architecture:** `S3UrlBuilderAwsSdkTest` compares against URLs recorded from the SDK instead of calling it.
`S3UrlBuilderLiveTest` uploads its fixtures with the `aws` CLI. The version catalog and build script then drop the SDK.

**Tech Stack:** Java 8 toolchain, JUnit 5.13 parameterized tests, Gradle Kotlin DSL with a version catalog, mise, AWS
CLI v2.

**Spec:** `docs/superpowers/specs/2026-12-15-remove-aws-sdk-design.md`

**Issue:** <https://github.com/Widen/urlbuilder/issues/63>

## Global Constraints

- Test sources compile on the Java 8 toolchain: no `List.of`, `ProcessBuilder.Redirect.DISCARD`,
  `InputStream.readAllBytes`, or `var`.
- Java style matches the repo: braces on their own line, 4-space indent, lines at most 120 columns.
- No change under `src/main`.
- No `com.amazonaws` artifact on any Gradle configuration after Task 3.
- Agents never run `liveTest` or `mise run live-test`: it writes to S3 buckets in the `dev` account. Uriah runs it.
- Run Gradle as `mise exec -- ./gradlew ... -q --console=plain` and check for `BUILD FAILED`.

## Review Focus

- A key added to `S3UrlBuilderAwsSdkTest.keys` without recorded URLs: the live tests would use it while the SDK
  comparison silently skips it. Task 1 adds `recordsEveryKeyInBothStyles`.
- A recorded table that compares nothing, such as an `assertSameUrl` that ignores the signature: Task 1 step 3 breaks
  one recorded signature and expects a failure.
- The `aws` CLI missing or failing during the live-test upload: the upload throws with the CLI's output, so the cause
  appears in the first failure rather than as 8 `NoSuchKey` failures. Task 2 covers this, and Uriah's live run checks
  it.
- Unicode and punctuation keys (`ünïcødé/😀.png`, `a b@c:d(1)*~!$&'=,;.txt`, `a///b//`) passed to `aws` as arguments:
  `ProcessBuilder` passes them without a shell, so no quoting applies. Uriah's live run checks it.

---

### Task 1: Compare against recorded SDK URLs

**Files:**

- Modify: `src/test/java/com/widen/urlbuilder/S3UrlBuilderAwsSdkTest.java`

**Interfaces:**

- Consumes: nothing.
- Produces: `static final String[] keys` stays unchanged, because `S3UrlBuilderLiveTest` uses it.
- [ ] **Step 1: Rewrite the test class to use recorded URLs**

Remove every `com.amazonaws` import and the `sdkClient`, `sdkV4Client`, and `oneHourFromNow` helpers. Keep `accessKey`,
`secretKey`, `expiration`, `amzDate`, `keys`, and `queryParameters` as they are.

Replace the class Javadoc with this text exactly:

```java
/**
 * Compares the presigned URLs S3UrlBuilder writes with URLs that the AWS SDK for Java v1 presigned for the same
 * requests. The SDK presigns with the same Signature Version 2 and Signature Version 4, and these tests need no
 * network or real credentials.
 *
 * <p>The expected URLs were recorded on 2026-12-15 from {@code com.amazonaws:aws-java-sdk-s3:1.12.797}, the last v1
 * release and the only AWS SDK that still presigns with SigV2. These tests called the SDK directly until it was
 * removed from the build: v1 is past end of support, and its Jackson 2.17.2 dependency had open security advisories.
 * Recording its output keeps the same checks without the dependency. SigV2 URLs expire at {@code 1522540800}. Each
 * SigV4 URL carries the time the SDK signed it in {@code X-Amz-Date}, and the builder signs at that time.
 *
 * <p>To record a new case, add the SDK back as a test dependency in {@code gradle/libs.versions.toml}:
 *
 * <pre>
 * aws-java-sdk-s3 = { module = "com.amazonaws:aws-java-sdk-s3", version = "1.12.797" }
 * </pre>
 *
 * <p>and {@code testImplementation(libs.aws.java.sdk.s3)} in {@code build.gradle.kts}. Presign the case with a client
 * like this one, with {@code "S3SignerType"} for SigV2 or {@code "AWSS3V4SignerType"} for SigV4, add the URL to the
 * matching table below, and remove the SDK again:
 *
 * <pre>
 * AmazonS3 sdk = AmazonS3ClientBuilder.standard()
 *     .withCredentials(new AWSStaticCredentialsProvider(new BasicAWSCredentials(accessKey, secretKey)))
 *     .withRegion("us-east-1")
 *     .withPathStyleAccessEnabled(pathStyle)
 *     .withClientConfiguration(new ClientConfiguration().withSignerOverride("S3SignerType"))
 *     .build();
 * URL url = sdk.generatePresignedUrl("test-bucket", key, Date.from(expiration));
 * </pre>
 *
 * <p>A session-token case uses {@code BasicSessionCredentials}, and a response-header case passes a
 * {@code GeneratePresignedUrlRequest} with {@code ResponseHeaderOverrides}.
 */
```

Add these `@MethodSource` tables, with each URL copied exactly as written (use
`org.junit.jupiter.params.provider.Arguments.arguments`):

```java
static Stream<Arguments> signatureVersion2Urls()
{
    return Stream.of(
        arguments("test-key.txt", false, "https://test-bucket.s3.amazonaws.com/test-key.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=FVqoWIDVsHpA9fs348ttcl%2F2dnc%3D"),
        arguments("docs/a+b é.txt", false, "https://test-bucket.s3.amazonaws.com/docs/a%2Bb%20%C3%A9.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=cGCkOG6xCEMgoiZO5VjUZ6XxbtY%3D"),
        arguments("a%20b.txt", false, "https://test-bucket.s3.amazonaws.com/a%2520b.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=kyPPZAWg3K2sO2DAZjJ%2Bwt8uMLk%3D"),
        arguments("a b@c:d(1)*~!$&'=,;.txt", false, "https://test-bucket.s3.amazonaws.com/a%20b%40c%3Ad%281%29%2A~%21%24%26%27%3D%2C%3B.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=aKG9pyulsF%2FtyMlynVeW67mm7Bk%3D"),
        arguments("folder/", false, "https://test-bucket.s3.amazonaws.com/folder/?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=IPo4xIPKJEheAukpzuyX3o0l4mk%3D"),
        arguments("a//b", false, "https://test-bucket.s3.amazonaws.com/a/%2Fb?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=955RcE3c%2FcUwvKMbA%2F4cU6L7ryE%3D"),
        arguments("a///b//", false, "https://test-bucket.s3.amazonaws.com/a/%2F%2Fb/%2F?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=zZqbUDSxQO0dh%2FUoKUSPnZ2NCvo%3D"),
        arguments("ünïcødé/😀.png", false, "https://test-bucket.s3.amazonaws.com/%C3%BCn%C3%AFc%C3%B8d%C3%A9/%F0%9F%98%80.png?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=m0B5q2t2GIFplfqA1HiAsPmAOgE%3D"),
        arguments("test-key.txt", true, "https://s3.amazonaws.com/test-bucket/test-key.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=FVqoWIDVsHpA9fs348ttcl%2F2dnc%3D"),
        arguments("docs/a+b é.txt", true, "https://s3.amazonaws.com/test-bucket/docs/a%2Bb%20%C3%A9.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=cGCkOG6xCEMgoiZO5VjUZ6XxbtY%3D"),
        arguments("a%20b.txt", true, "https://s3.amazonaws.com/test-bucket/a%2520b.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=kyPPZAWg3K2sO2DAZjJ%2Bwt8uMLk%3D"),
        arguments("a b@c:d(1)*~!$&'=,;.txt", true, "https://s3.amazonaws.com/test-bucket/a%20b%40c%3Ad%281%29%2A~%21%24%26%27%3D%2C%3B.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=aKG9pyulsF%2FtyMlynVeW67mm7Bk%3D"),
        arguments("folder/", true, "https://s3.amazonaws.com/test-bucket/folder/?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=IPo4xIPKJEheAukpzuyX3o0l4mk%3D"),
        arguments("a//b", true, "https://s3.amazonaws.com/test-bucket/a/%2Fb?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=955RcE3c%2FcUwvKMbA%2F4cU6L7ryE%3D"),
        arguments("a///b//", true, "https://s3.amazonaws.com/test-bucket/a/%2F%2Fb/%2F?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=zZqbUDSxQO0dh%2FUoKUSPnZ2NCvo%3D"),
        arguments("ünïcødé/😀.png", true, "https://s3.amazonaws.com/test-bucket/%C3%BCn%C3%AFc%C3%B8d%C3%A9/%F0%9F%98%80.png?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=m0B5q2t2GIFplfqA1HiAsPmAOgE%3D"));
}

static Stream<Arguments> signatureVersion2SessionTokenUrls()
{
    return Stream.of(
        arguments("test-key.txt", "https://test-bucket.s3.amazonaws.com/test-key.txt?x-amz-security-token=session%2Ftoken%2B%3D&AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=UvWi2T3MuUz6hv8yLXfWp9tGiy8%3D"),
        arguments("docs/a+b é.txt", "https://test-bucket.s3.amazonaws.com/docs/a%2Bb%20%C3%A9.txt?x-amz-security-token=session%2Ftoken%2B%3D&AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=%2B41%2FfKZS15Ose7a3tDrArNmdxGQ%3D"));
}

static Stream<Arguments> signatureVersion2ResponseHeaderUrls()
{
    return Stream.of(
        arguments("report.pdf", "https://test-bucket.s3.amazonaws.com/docs/report.pdf?response-content-disposition=attachment%3B%20filename%3D%22report.pdf%22&response-content-type=application%2Fpdf&AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=z9guPZKqAtI6X3qZeQjf2jO8TOU%3D"),
        arguments("Quarterly Report é+1.pdf", "https://test-bucket.s3.amazonaws.com/docs/report.pdf?response-content-disposition=attachment%3B%20filename%3D%22Quarterly%20Report%20e%2B1.pdf%22%3B%20filename%2A%3DUTF-8%27%27Quarterly%2520Report%2520%25C3%25A9%252B1.pdf&response-content-type=application%2Fpdf&AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800&Signature=q6Jo0Jy%2FE5WqUnynChcmoQwhm88%3D"));
}

static Stream<Arguments> signatureVersion4Urls()
{
    return Stream.of(
        arguments("test-key.txt", false, "https://test-bucket.s3.amazonaws.com/test-key.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=7b20226e16c3ebc950025b18e5133da9b714749358ceac1e2848424a05f619df"),
        arguments("docs/a+b é.txt", false, "https://test-bucket.s3.amazonaws.com/docs/a%2Bb%20%C3%A9.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=d99c8704fe0342e4f19046b9262558a795d742e4ce38c5da5663addb04acf331"),
        arguments("a%20b.txt", false, "https://test-bucket.s3.amazonaws.com/a%2520b.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=91604730b62dac44ce4de4c1947ed9ade54e3c061c6242eeee0740df92179c00"),
        arguments("a b@c:d(1)*~!$&'=,;.txt", false, "https://test-bucket.s3.amazonaws.com/a%20b%40c%3Ad%281%29%2A~%21%24%26%27%3D%2C%3B.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=c53d3496c8a66cdfc126f5a8a80777966c4fc140647707a1702a5cf898d50771"),
        arguments("folder/", false, "https://test-bucket.s3.amazonaws.com/folder/?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=403a2aa5e6f3a3852fa6274c8b50baca3da421b6b02ef610666e9b4472d9122f"),
        arguments("a//b", false, "https://test-bucket.s3.amazonaws.com/a/%2Fb?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=44889332f512ea1e1e7b49a033cf00c2f9013d34eea02e4f70b47c5ebc848d0c"),
        arguments("a///b//", false, "https://test-bucket.s3.amazonaws.com/a/%2F%2Fb/%2F?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=bf24c5a804907495e1d28845b04f2fe87488354ca2e85dd4f802a15da756798a"),
        arguments("ünïcødé/😀.png", false, "https://test-bucket.s3.amazonaws.com/%C3%BCn%C3%AFc%C3%B8d%C3%A9/%F0%9F%98%80.png?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=58a7967538fa95eabc6296a5f25816b25fe7db2be908f3cfe16f7bbf5a62d739"),
        arguments("test-key.txt", true, "https://s3.amazonaws.com/test-bucket/test-key.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=15f4bfcf5a2c645421fa1977a6a4610dc0575e359dc0af57eb8d82a304633623"),
        arguments("docs/a+b é.txt", true, "https://s3.amazonaws.com/test-bucket/docs/a%2Bb%20%C3%A9.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=c2369c364b6e228a1d0791dea865a8807403082e5083376a482bbd27515c1681"),
        arguments("a%20b.txt", true, "https://s3.amazonaws.com/test-bucket/a%2520b.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=5903be02a41026594eab4ea78de384f6e3ad8296e044dc6596a8c2078e45da6f"),
        arguments("a b@c:d(1)*~!$&'=,;.txt", true, "https://s3.amazonaws.com/test-bucket/a%20b%40c%3Ad%281%29%2A~%21%24%26%27%3D%2C%3B.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=3528c9987014a7a65617c32b902cdf81c4c4d50f7b19cd2eb968b3995c1a309e"),
        arguments("folder/", true, "https://s3.amazonaws.com/test-bucket/folder/?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=5dc8a3e5ede07a33cc30c0364f25516b5ac1f70d6439b6e03684e173afdd4353"),
        arguments("a//b", true, "https://s3.amazonaws.com/test-bucket/a/%2Fb?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=4dedcda7f91aeadd8c2018a784273d352270e774b459ffece073faebf4a9bd00"),
        arguments("a///b//", true, "https://s3.amazonaws.com/test-bucket/a/%2F%2Fb/%2F?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=12dc5fb08b5adbb5b80b2f44f7e989536de6c5ce25932aef44ae7585e01933de"),
        arguments("ünïcødé/😀.png", true, "https://s3.amazonaws.com/test-bucket/%C3%BCn%C3%AFc%C3%B8d%C3%A9/%F0%9F%98%80.png?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=3597c39396430fbb80b92f247ef19336cd68160e213b9c4b9ec11afce6a06ee7"));
}

static Stream<Arguments> signatureVersion4SessionTokenUrls()
{
    return Stream.of(
        arguments("test-key.txt", "https://test-bucket.s3.amazonaws.com/test-key.txt?X-Amz-Security-Token=session%2Ftoken%2B%3D&X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=a8ab79b25340d2d9dcc70583f4db7e33c63487d4c1efa0b10503c6a8977f17ef"),
        arguments("docs/a+b é.txt", "https://test-bucket.s3.amazonaws.com/docs/a%2Bb%20%C3%A9.txt?X-Amz-Security-Token=session%2Ftoken%2B%3D&X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=e061c52c41aced37fcf058b445ac3524692277db6797848f9e15bd758ccee0ec"));
}

static Stream<Arguments> signatureVersion4ResponseHeaderUrls()
{
    return Stream.of(
        arguments("report.pdf", "https://test-bucket.s3.amazonaws.com/docs/report.pdf?response-content-disposition=attachment%3B%20filename%3D%22report.pdf%22&response-content-type=application%2Fpdf&X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=2d3f625c232c341657d4722715fe3e64be1ce62252ef52104b09224e4ec3ce80"),
        arguments("Quarterly Report é+1.pdf", "https://test-bucket.s3.amazonaws.com/docs/report.pdf?response-content-disposition=attachment%3B%20filename%3D%22Quarterly%20Report%20e%2B1.pdf%22%3B%20filename%2A%3DUTF-8%27%27Quarterly%2520Report%2520%25C3%25A9%252B1.pdf&response-content-type=application%2Fpdf&X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=b214d6d3e4989265dee2babd66e01c33e1c492614f8f3815b845aa6dcb76afd6"));
}

private static final String customEndpointUrl = "http://localhost:9000/test-bucket/docs/a%2Bb%20%C3%A9.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Signature=410b96ab8be7f120e174bd4d5c2bb3e4be8168f1ff2ac2ce617ed07b1e6db7a5";
```

Each table method gets a one-line Javadoc naming the SDK signer and options it was recorded with, such as "Recorded with
`S3SignerType`, virtual-host and path style". Wrap the URL literals with `+` where a line passes 120 columns.

Change the tests to these signatures, each with `@ParameterizedTest` and `@MethodSource("TABLE")`. Each builds the same
`S3UrlBuilder` it builds today and calls `assertSameUrl(sdkUrl, builder.toString(), key or filename)`. The SigV4 tests
pass the builder through `signedAsSdkSigned(builder, sdkUrl)` first.

| Test | Table |
| --- | --- |
| `signsLikeAwsSdk(String key, boolean pathStyle, String sdkUrl)` | `signatureVersion2Urls` |
| `signsSessionTokenLikeAwsSdk(String key, String sdkUrl)` | `signatureVersion2SessionTokenUrls` |
| `signsResponseHeadersLikeAwsSdk(String filename, String sdkUrl)` | `signatureVersion2ResponseHeaderUrls` |
| `signsV4LikeAwsSdk(String key, boolean pathStyle, String sdkUrl)` | `signatureVersion4Urls` |
| `signsV4SessionTokenLikeAwsSdk(String key, String sdkUrl)` | `signatureVersion4SessionTokenUrls` |
| `signsV4ResponseHeadersLikeAwsSdk(String filename, String sdkUrl)` | `signatureVersion4ResponseHeaderUrls` |

`signsV4CustomEndpointWithPortLikeAwsSdk()` stays a `@Test` and compares against `customEndpointUrl`, with its existing
prefix assertion.

Change the helpers to take the URL as a `String`: `signedAsSdkSigned(S3UrlBuilder builder, String sdkUrl)` and
`assertSameUrl(String expected, String actual, String message)`. Their bodies stay the same except for
`URI.create(sdkUrl)` and `URI.create(expected)`.

Add the Review Focus guard:

```java
@Test
void recordsEveryKeyInBothStyles()
{
    List<String> expected = new ArrayList<>();
    for (String key : keys)
    {
        expected.add(key + " false");
        expected.add(key + " true");
    }
    Collections.sort(expected);

    assertEquals(expected, recordedCases(signatureVersion2Urls()));
    assertEquals(expected, recordedCases(signatureVersion4Urls()));
}
```

`recordedCases(Stream<Arguments> table)` returns the sorted list of `get()[0] + " " + get()[1]` for each row.

- [ ] **Step 2: Run the class**

```sh
mise exec -- ./gradlew test --tests 'S3UrlBuilderAwsSdkTest' -q --console=plain 2>&1 | tail -30; echo "exit=${PIPESTATUS[0]}"
```

Expected: `exit=0`, no `BUILD FAILED`, and 42 test results in
`build/test-results/test/TEST-com.widen.urlbuilder.S3UrlBuilderAwsSdkTest.xml` (`tests="42"`).

- [ ] **Step 3: Check that the tables are compared**

Change the last character of the first `signatureVersion2Urls` signature (`...2dnc%3D` to `...2dnd%3D`) and rerun step
2. Expected: `signsLikeAwsSdk` fails on `test-key.txt`. Restore the character and rerun step 2 to green.

- [ ] **Step 4: Commit**

```sh
git add src/test/java/com/widen/urlbuilder/S3UrlBuilderAwsSdkTest.java
git commit -m "test(s3): compare presigned URLs with recorded AWS SDK output"
```

### Task 2: Upload live-test fixtures with the AWS CLI

**Files:**

- Modify: `src/test/java/com/widen/urlbuilder/S3UrlBuilderLiveTest.java`
- Modify: `mise.toml`

**Interfaces:**

- Consumes: `S3UrlBuilderAwsSdkTest.keys` (Task 1, unchanged).
- Produces: nothing.
- [ ] **Step 1: Pin the AWS CLI in `mise.toml`**

Add `aws = "2"` under `[tools]`, after `java`.

- [ ] **Step 2: Replace the SDK upload**

Remove the three `com.amazonaws` imports. Change `upload` to
`static void upload(String bucket, String region) throws IOException, InterruptedException` and declare the same
exceptions on `uploadFixtures()`. For each key in `S3UrlBuilderAwsSdkTest.keys`, it writes the key's UTF-8 bytes to one
temporary file and runs this command through `ProcessBuilder`, with `redirectErrorStream(true)`:

```text
aws s3api put-object --bucket BUCKET --key KEY --body FILE --region REGION
```

It reads the process output with `IOUtils.toString(process.getInputStream(), StandardCharsets.UTF_8)` before
`waitFor()`. On a non-zero exit it throws `IllegalStateException` with the key, the exit code, and the output. It
deletes the temporary file in a `finally`.

- [ ] **Step 3: Update the class Javadoc**

Replace the sentence "Each run uploads the fixture objects again, overwriting the last run's." with this text exactly:

```java
 * Each run uploads the fixture objects again with {@code aws s3api put-object}, overwriting the last run's;
 * {@code mise.toml} pins the {@code aws} CLI.
 *
 * <p>The upload used the AWS SDK for Java v1 until the SDK was removed from the build; {@link S3UrlBuilderAwsSdkTest}
 * says why and how to add it back. With the SDK back, {@code AmazonS3.putObject(bucket, key, key)} can replace the
 * {@code aws} calls.
```

- [ ] **Step 4: Compile and run the unit tests**

```sh
mise exec -- ./gradlew test -q --console=plain 2>&1 | tail -30; echo "exit=${PIPESTATUS[0]}"
```

Expected: `exit=0` and no `BUILD FAILED`. The live tests are excluded from `test`.

- [ ] **Step 5: Commit**

```sh
git add mise.toml src/test/java/com/widen/urlbuilder/S3UrlBuilderLiveTest.java
git commit -m "test(s3): upload live-test fixtures with the aws CLI"
```

### Task 3: Remove the SDK from the build

**Files:**

- Modify: `gradle/libs.versions.toml`
- Modify: `build.gradle.kts`

**Interfaces:**

- Consumes: Tasks 1 and 2, after which no test imports `com.amazonaws`.
- Produces: nothing.
- [ ] **Step 1: Confirm nothing imports the SDK**

```sh
rg -n 'com\.amazonaws' src
```

Expected: matches only in the Javadoc of `S3UrlBuilderAwsSdkTest`, and no `import` line.

- [ ] **Step 2: Remove the SDK entries**

In `gradle/libs.versions.toml`, delete the `# The last AWS SDK v1 release...` comment, `aws-sdk-v1 = "1.12.797"`, and
the `aws-java-sdk-s3` library line. In `build.gradle.kts`, delete `testImplementation(libs.aws.java.sdk.s3)`.

Also remove `slf4j-simple`, which no test uses: delete `slf4j = "2.0.17"` and the `slf4j-simple` library line from
`gradle/libs.versions.toml`, and `testImplementation(libs.slf4j.simple)` from `build.gradle.kts`. If the version on the
branch differs (an update PR may have merged), delete the `slf4j` line whatever its value.

- [ ] **Step 3: Verify the dependency is gone and the tests pass on both JVMs**

```sh
mise exec -- ./gradlew dependencies -q --console=plain 2>&1 | rg -c 'amazonaws|jackson|slf4j'
```

Expected: no output.

```sh
mise exec -- ./gradlew test testOnJava21 javadoc -q --console=plain 2>&1 | tail -30; echo "exit=${PIPESTATUS[0]}"
```

Expected: `exit=0` and no `BUILD FAILED`.

- [ ] **Step 4: Commit**

```sh
git add gradle/libs.versions.toml build.gradle.kts
git commit -m "build(deps): remove the AWS SDK and slf4j-simple test dependencies"
```

## Before merge

- [ ] Uriah runs `aws-vault exec dev -- mise run live-test`, and every live test passes.
