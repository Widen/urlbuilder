package com.widen.urlbuilder;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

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
class S3UrlBuilderAwsSdkTest
{
    private static final String accessKey = "AKIAIOSFODNN7EXAMPLE";

    private static final String secretKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY";

    private static final Instant expiration = Instant.ofEpochSecond(1522540800L);

    private static final DateTimeFormatter amzDate =
        DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    static final String[] keys = {
        "test-key.txt",
        "docs/a+b é.txt",
        "a%20b.txt",
        "a b@c:d(1)*~!$&'=,;.txt",
        "folder/",
        "a//b",
        "a///b//",
        "ünïcødé/😀.png"
    };

    /**
     * Recorded with {@code S3SignerType}, virtual-host and path style.
     */
    static Stream<Arguments> signatureVersion2Urls()
    {
        return Stream.of(
            arguments("test-key.txt", false,
                "https://test-bucket.s3.amazonaws.com/test-key.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=FVqoWIDVsHpA9fs348ttcl%2F2dnc%3D"),
            arguments("docs/a+b é.txt", false,
                "https://test-bucket.s3.amazonaws.com/docs/a%2Bb%20%C3%A9.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=cGCkOG6xCEMgoiZO5VjUZ6XxbtY%3D"),
            arguments("a%20b.txt", false,
                "https://test-bucket.s3.amazonaws.com/a%2520b.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=kyPPZAWg3K2sO2DAZjJ%2Bwt8uMLk%3D"),
            arguments("a b@c:d(1)*~!$&'=,;.txt", false,
                "https://test-bucket.s3.amazonaws.com/a%20b%40c%3Ad%281%29%2A~%21%24%26%27%3D%2C%3B.txt"
                    + "?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=aKG9pyulsF%2FtyMlynVeW67mm7Bk%3D"),
            arguments("folder/", false,
                "https://test-bucket.s3.amazonaws.com/folder/?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=IPo4xIPKJEheAukpzuyX3o0l4mk%3D"),
            arguments("a//b", false,
                "https://test-bucket.s3.amazonaws.com/a/%2Fb?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=955RcE3c%2FcUwvKMbA%2F4cU6L7ryE%3D"),
            arguments("a///b//", false,
                "https://test-bucket.s3.amazonaws.com/a/%2F%2Fb/%2F?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=zZqbUDSxQO0dh%2FUoKUSPnZ2NCvo%3D"),
            arguments("ünïcødé/😀.png", false,
                "https://test-bucket.s3.amazonaws.com/%C3%BCn%C3%AFc%C3%B8d%C3%A9/%F0%9F%98%80.png"
                    + "?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=m0B5q2t2GIFplfqA1HiAsPmAOgE%3D"),
            arguments("test-key.txt", true,
                "https://s3.amazonaws.com/test-bucket/test-key.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=FVqoWIDVsHpA9fs348ttcl%2F2dnc%3D"),
            arguments("docs/a+b é.txt", true,
                "https://s3.amazonaws.com/test-bucket/docs/a%2Bb%20%C3%A9.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=cGCkOG6xCEMgoiZO5VjUZ6XxbtY%3D"),
            arguments("a%20b.txt", true,
                "https://s3.amazonaws.com/test-bucket/a%2520b.txt?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=kyPPZAWg3K2sO2DAZjJ%2Bwt8uMLk%3D"),
            arguments("a b@c:d(1)*~!$&'=,;.txt", true,
                "https://s3.amazonaws.com/test-bucket/a%20b%40c%3Ad%281%29%2A~%21%24%26%27%3D%2C%3B.txt"
                    + "?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=aKG9pyulsF%2FtyMlynVeW67mm7Bk%3D"),
            arguments("folder/", true,
                "https://s3.amazonaws.com/test-bucket/folder/?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=IPo4xIPKJEheAukpzuyX3o0l4mk%3D"),
            arguments("a//b", true,
                "https://s3.amazonaws.com/test-bucket/a/%2Fb?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=955RcE3c%2FcUwvKMbA%2F4cU6L7ryE%3D"),
            arguments("a///b//", true,
                "https://s3.amazonaws.com/test-bucket/a/%2F%2Fb/%2F?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=zZqbUDSxQO0dh%2FUoKUSPnZ2NCvo%3D"),
            arguments("ünïcødé/😀.png", true,
                "https://s3.amazonaws.com/test-bucket/%C3%BCn%C3%AFc%C3%B8d%C3%A9/%F0%9F%98%80.png"
                    + "?AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=m0B5q2t2GIFplfqA1HiAsPmAOgE%3D"));
    }

    /**
     * Recorded with {@code S3SignerType} and {@code BasicSessionCredentials}, virtual-host style.
     */
    static Stream<Arguments> signatureVersion2SessionTokenUrls()
    {
        return Stream.of(
            arguments("test-key.txt",
                "https://test-bucket.s3.amazonaws.com/test-key.txt?x-amz-security-token=session%2Ftoken%2B%3D"
                    + "&AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=UvWi2T3MuUz6hv8yLXfWp9tGiy8%3D"),
            arguments("docs/a+b é.txt",
                "https://test-bucket.s3.amazonaws.com/docs/a%2Bb%20%C3%A9.txt"
                    + "?x-amz-security-token=session%2Ftoken%2B%3D&AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=%2B41%2FfKZS15Ose7a3tDrArNmdxGQ%3D"));
    }

    /**
     * Recorded with {@code S3SignerType} and {@code ResponseHeaderOverrides}, virtual-host style.
     */
    static Stream<Arguments> signatureVersion2ResponseHeaderUrls()
    {
        return Stream.of(
            arguments("report.pdf",
                "https://test-bucket.s3.amazonaws.com/docs/report.pdf"
                    + "?response-content-disposition=attachment%3B%20filename%3D%22report.pdf%22"
                    + "&response-content-type=application%2Fpdf&AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE"
                    + "&Expires=1522540800&Signature=z9guPZKqAtI6X3qZeQjf2jO8TOU%3D"),
            arguments("Quarterly Report é+1.pdf",
                "https://test-bucket.s3.amazonaws.com/docs/report.pdf?response-content-disposition=attachment%3B"
                    + "%20filename%3D%22Quarterly%20Report%20e%2B1.pdf%22%3B%20filename%2A%3DUTF-8%27%27Quarterly"
                    + "%2520Report%2520%25C3%25A9%252B1.pdf&response-content-type=application%2Fpdf"
                    + "&AWSAccessKeyId=AKIAIOSFODNN7EXAMPLE&Expires=1522540800"
                    + "&Signature=q6Jo0Jy%2FE5WqUnynChcmoQwhm88%3D"));
    }

    /**
     * Recorded with {@code AWSS3V4SignerType}, virtual-host and path style.
     */
    static Stream<Arguments> signatureVersion4Urls()
    {
        return Stream.of(
            arguments("test-key.txt", false,
                "https://test-bucket.s3.amazonaws.com/test-key.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=7b20226e16c3ebc950025b18e5133da9b714749358ceac1e2848424a05f619df"),
            arguments("docs/a+b é.txt", false,
                "https://test-bucket.s3.amazonaws.com/docs/a%2Bb%20%C3%A9.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=d99c8704fe0342e4f19046b9262558a795d742e4ce38c5da5663addb04acf331"),
            arguments("a%20b.txt", false,
                "https://test-bucket.s3.amazonaws.com/a%2520b.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=91604730b62dac44ce4de4c1947ed9ade54e3c061c6242eeee0740df92179c00"),
            arguments("a b@c:d(1)*~!$&'=,;.txt", false,
                "https://test-bucket.s3.amazonaws.com/a%20b%40c%3Ad%281%29%2A~%21%24%26%27%3D%2C%3B.txt"
                    + "?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host"
                    + "&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=c53d3496c8a66cdfc126f5a8a80777966c4fc140647707a1702a5cf898d50771"),
            arguments("folder/", false,
                "https://test-bucket.s3.amazonaws.com/folder/?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=403a2aa5e6f3a3852fa6274c8b50baca3da421b6b02ef610666e9b4472d9122f"),
            arguments("a//b", false,
                "https://test-bucket.s3.amazonaws.com/a/%2Fb?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=44889332f512ea1e1e7b49a033cf00c2f9013d34eea02e4f70b47c5ebc848d0c"),
            arguments("a///b//", false,
                "https://test-bucket.s3.amazonaws.com/a/%2F%2Fb/%2F?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=bf24c5a804907495e1d28845b04f2fe87488354ca2e85dd4f802a15da756798a"),
            arguments("ünïcødé/😀.png", false,
                "https://test-bucket.s3.amazonaws.com/%C3%BCn%C3%AFc%C3%B8d%C3%A9/%F0%9F%98%80.png"
                    + "?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host"
                    + "&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=58a7967538fa95eabc6296a5f25816b25fe7db2be908f3cfe16f7bbf5a62d739"),
            arguments("test-key.txt", true,
                "https://s3.amazonaws.com/test-bucket/test-key.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=15f4bfcf5a2c645421fa1977a6a4610dc0575e359dc0af57eb8d82a304633623"),
            arguments("docs/a+b é.txt", true,
                "https://s3.amazonaws.com/test-bucket/docs/a%2Bb%20%C3%A9.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=c2369c364b6e228a1d0791dea865a8807403082e5083376a482bbd27515c1681"),
            arguments("a%20b.txt", true,
                "https://s3.amazonaws.com/test-bucket/a%2520b.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=5903be02a41026594eab4ea78de384f6e3ad8296e044dc6596a8c2078e45da6f"),
            arguments("a b@c:d(1)*~!$&'=,;.txt", true,
                "https://s3.amazonaws.com/test-bucket/a%20b%40c%3Ad%281%29%2A~%21%24%26%27%3D%2C%3B.txt"
                    + "?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host"
                    + "&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=3528c9987014a7a65617c32b902cdf81c4c4d50f7b19cd2eb968b3995c1a309e"),
            arguments("folder/", true,
                "https://s3.amazonaws.com/test-bucket/folder/?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=5dc8a3e5ede07a33cc30c0364f25516b5ac1f70d6439b6e03684e173afdd4353"),
            arguments("a//b", true,
                "https://s3.amazonaws.com/test-bucket/a/%2Fb?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=4dedcda7f91aeadd8c2018a784273d352270e774b459ffece073faebf4a9bd00"),
            arguments("a///b//", true,
                "https://s3.amazonaws.com/test-bucket/a/%2F%2Fb/%2F?X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=12dc5fb08b5adbb5b80b2f44f7e989536de6c5ce25932aef44ae7585e01933de"),
            arguments("ünïcødé/😀.png", true,
                "https://s3.amazonaws.com/test-bucket/%C3%BCn%C3%AFc%C3%B8d%C3%A9/%F0%9F%98%80.png"
                    + "?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host"
                    + "&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=3597c39396430fbb80b92f247ef19336cd68160e213b9c4b9ec11afce6a06ee7"));
    }

    /**
     * Recorded with {@code AWSS3V4SignerType} and {@code BasicSessionCredentials}, virtual-host style.
     */
    static Stream<Arguments> signatureVersion4SessionTokenUrls()
    {
        return Stream.of(
            arguments("test-key.txt",
                "https://test-bucket.s3.amazonaws.com/test-key.txt?X-Amz-Security-Token=session%2Ftoken%2B%3D"
                    + "&X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host"
                    + "&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=a8ab79b25340d2d9dcc70583f4db7e33c63487d4c1efa0b10503c6a8977f17ef"),
            arguments("docs/a+b é.txt",
                "https://test-bucket.s3.amazonaws.com/docs/a%2Bb%20%C3%A9.txt"
                    + "?X-Amz-Security-Token=session%2Ftoken%2B%3D&X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=e061c52c41aced37fcf058b445ac3524692277db6797848f9e15bd758ccee0ec"));
    }

    /**
     * Recorded with {@code AWSS3V4SignerType} and {@code ResponseHeaderOverrides}, virtual-host style.
     */
    static Stream<Arguments> signatureVersion4ResponseHeaderUrls()
    {
        return Stream.of(
            arguments("report.pdf",
                "https://test-bucket.s3.amazonaws.com/docs/report.pdf"
                    + "?response-content-disposition=attachment%3B%20filename%3D%22report.pdf%22"
                    + "&response-content-type=application%2Fpdf&X-Amz-Algorithm=AWS4-HMAC-SHA256"
                    + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=2d3f625c232c341657d4722715fe3e64be1ce62252ef52104b09224e4ec3ce80"),
            arguments("Quarterly Report é+1.pdf",
                "https://test-bucket.s3.amazonaws.com/docs/report.pdf?response-content-disposition=attachment%3B"
                    + "%20filename%3D%22Quarterly%20Report%20e%2B1.pdf%22%3B%20filename%2A%3DUTF-8%27%27Quarterly"
                    + "%2520Report%2520%25C3%25A9%252B1.pdf&response-content-type=application%2Fpdf"
                    + "&X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host"
                    + "&X-Amz-Expires=3599"
                    + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
                    + "&X-Amz-Signature=b214d6d3e4989265dee2babd66e01c33e1c492614f8f3815b845aa6dcb76afd6"));
    }

    /**
     * Recorded with {@code AWSS3V4SignerType}, path style, at the endpoint {@code http://localhost:9000}.
     */
    private static final String customEndpointUrl =
        "http://localhost:9000/test-bucket/docs/a%2Bb%20%C3%A9.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256"
            + "&X-Amz-Date=20261215T140045Z&X-Amz-SignedHeaders=host&X-Amz-Expires=3599"
            + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20261215%2Fus-east-1%2Fs3%2Faws4_request"
            + "&X-Amz-Signature=410b96ab8be7f120e174bd4d5c2bb3e4be8168f1ff2ac2ce617ed07b1e6db7a5";

    @ParameterizedTest
    @MethodSource("signatureVersion2Urls")
    void signsLikeAwsSdk(String key, boolean pathStyle, String sdkUrl)
    {
        S3UrlBuilder builder = new S3UrlBuilder("test-bucket", key)
            .usingSsl()
            .expireAt(expiration)
            .usingSignatureVersion2()
            .usingCredentials(accessKey, secretKey);
        if (pathStyle)
        {
            builder.usingBucketInPath();
        }

        assertSameUrl(sdkUrl, builder.toString(), key);
    }

    @ParameterizedTest
    @MethodSource("signatureVersion2SessionTokenUrls")
    void signsSessionTokenLikeAwsSdk(String key, String sdkUrl)
    {
        String url = new S3UrlBuilder("test-bucket", key)
            .usingSsl()
            .expireAt(expiration)
            .usingSignatureVersion2()
            .usingCredentials(accessKey, secretKey, "session/token+=")
            .toString();

        assertSameUrl(sdkUrl, url, key);
    }

    @ParameterizedTest
    @MethodSource("signatureVersion2ResponseHeaderUrls")
    void signsResponseHeadersLikeAwsSdk(String filename, String sdkUrl)
    {
        String url = new S3UrlBuilder("test-bucket", "docs/report.pdf")
            .usingSsl()
            .withAttachmentFilename(filename)
            .withContentType("application/pdf")
            .expireAt(expiration)
            .usingSignatureVersion2()
            .usingCredentials(accessKey, secretKey)
            .toString();

        assertSameUrl(sdkUrl, url, filename);
    }

    @ParameterizedTest
    @MethodSource("signatureVersion4Urls")
    void signsV4LikeAwsSdk(String key, boolean pathStyle, String sdkUrl)
    {
        S3UrlBuilder builder = new S3UrlBuilder("test-bucket", key)
            .withEndpoint("s3.amazonaws.com", "us-east-1")
            .usingSsl()
            .usingCredentials(accessKey, secretKey);
        if (pathStyle)
        {
            builder.usingBucketInPath();
        }

        assertSameUrl(sdkUrl, signedAsSdkSigned(builder, sdkUrl).toString(), key);
    }

    @ParameterizedTest
    @MethodSource("signatureVersion4SessionTokenUrls")
    void signsV4SessionTokenLikeAwsSdk(String key, String sdkUrl)
    {
        S3UrlBuilder builder = new S3UrlBuilder("test-bucket", key)
            .withEndpoint("s3.amazonaws.com", "us-east-1")
            .usingSsl()
            .usingCredentials(accessKey, secretKey, "session/token+=");

        assertSameUrl(sdkUrl, signedAsSdkSigned(builder, sdkUrl).toString(), key);
    }

    @ParameterizedTest
    @MethodSource("signatureVersion4ResponseHeaderUrls")
    void signsV4ResponseHeadersLikeAwsSdk(String filename, String sdkUrl)
    {
        S3UrlBuilder builder = new S3UrlBuilder("test-bucket", "docs/report.pdf")
            .withEndpoint("s3.amazonaws.com", "us-east-1")
            .usingSsl()
            .withAttachmentFilename(filename)
            .withContentType("application/pdf")
            .usingCredentials(accessKey, secretKey);

        assertSameUrl(sdkUrl, signedAsSdkSigned(builder, sdkUrl).toString(), filename);
    }

    @Test
    void signsV4CustomEndpointWithPortLikeAwsSdk()
    {
        S3UrlBuilder builder = new S3UrlBuilder("test-bucket", "docs/a+b é.txt")
            .withEndpoint("localhost:9000", "us-east-1")
            .usingSsl(false)
            .usingBucketInPath()
            .usingCredentials(accessKey, secretKey);

        String url = signedAsSdkSigned(builder, customEndpointUrl).toString();

        assertEquals("http://localhost:9000/test-bucket/",
            url.substring(0, "http://localhost:9000/test-bucket/".length()));
        assertSameUrl(customEndpointUrl, url, "localhost:9000");
    }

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

    private static List<String> recordedCases(Stream<Arguments> table)
    {
        return table
            .map(row -> row.get()[0] + " " + row.get()[1])
            .sorted()
            .collect(Collectors.toList());
    }

    /**
     * The SDK signed at the time it ran, so the builder signs at the SDK's X-Amz-Date for the SDK's X-Amz-Expires.
     */
    private static S3UrlBuilder signedAsSdkSigned(S3UrlBuilder builder, String sdkUrl)
    {
        Map<String, String> sdkParameters = queryParameters(URI.create(sdkUrl));
        Instant signingTime = amzDate.parse(sdkParameters.get("X-Amz-Date"), Instant::from);

        return builder
            .usingClock(Clock.fixed(signingTime, ZoneOffset.UTC))
            .expireIn(Duration.ofSeconds(Long.parseLong(sdkParameters.get("X-Amz-Expires"))));
    }

    private static void assertSameUrl(String expected, String actual, String message)
    {
        URI expectedUri = URI.create(expected);
        URI actualUri = URI.create(actual);

        assertEquals(expectedUri.getHost(), actualUri.getHost(), message);
        assertEquals(expectedUri.getPort(), actualUri.getPort(), message);
        assertEquals(expectedUri.getRawPath(), actualUri.getRawPath(), message);
        assertEquals(queryParameters(expectedUri), queryParameters(actualUri), message);
    }

    private static Map<String, String> queryParameters(URI uri)
    {
        Map<String, String> parameters = new TreeMap<>();
        for (String pair : uri.getRawQuery().split("&"))
        {
            String[] keyValue = pair.split("=", 2);
            parameters.put(PercentCodec.decode(keyValue[0]), PercentCodec.decode(keyValue[1]));
        }
        return parameters;
    }
}
