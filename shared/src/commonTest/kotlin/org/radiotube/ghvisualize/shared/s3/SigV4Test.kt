package org.radiotube.ghvisualize.shared.s3

import kotlin.test.Test
import kotlin.test.assertEquals
import org.radiotube.ghvisualize.shared.crypto.Crypto
import org.radiotube.ghvisualize.shared.wire.B64
import org.radiotube.ghvisualize.shared.wire.toHex

/**
 * SigV4 with test credentials generated from a fixed seed (see [seeded]), so
 * no real or published key is in the source. The cases are those of AWS's
 * published vectors: the aws-signing-test-suite (v4) of awslabs/aws-c-auth
 * (header and query signing), the key derivation example and the S3
 * presigned-URL example from the AWS documentation, and rusty-s3's
 * ListObjectsV2 vector. The expected values come from an independent SigV4
 * reference implementation (Python, hashlib and hmac only), which reproduces
 * every one of those published vectors with AWS's example keys and was then
 * run with the seeded keys.
 */
class SigV4Test {
    private val creds = seeded("ghvisualize SigV4 test")
    private val suiteTime = 1440938160L // 2015-08-30T12:36:00Z

    /**
     * An access key pair in AWS's shape, from [seed]: the id is `AKIA` and the
     * RFC 4648 base32 of the first 10 bytes of SHA-256("$seed/access-key-id"),
     * the secret the base64 of the first 30 bytes of SHA-256("$seed/secret-access-key").
     */
    private fun seeded(seed: String): S3Credentials {
        val id = Crypto.sha256("$seed/access-key-id".encodeToByteArray()).copyOf(10)
        val secret = Crypto.sha256("$seed/secret-access-key".encodeToByteArray()).copyOf(30)
        return S3Credentials("AKIA" + base32(id), B64.standard.encode(secret))
    }

    /** RFC 4648 base32 of a multiple of 5 bytes (so without padding). */
    private fun base32(bytes: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val out = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(alphabet[(buffer ushr bits) and 31])
            }
        }
        return out.toString()
    }

    @Test
    fun dates() {
        assertEquals("20150830T123600Z", SigV4.amzDate(suiteTime))
        assertEquals("20130524T000000Z", SigV4.amzDate(1369353600))
    }

    @Test
    fun signing_key_from_the_aws_documentation() {
        val key = SigV4.signingKey(creds.secretKey, "20120215", "us-east-1", "iam")
        assertEquals("2cc4b37dfd620e8385632aea1c9b2a6161ead0832b77401a02888d2db1ae3a92", key.toHex())
    }

    private fun header(method: String, query: List<Pair<String, String>>) =
        SigV4.authorizationHeader(
            creds, method, "/", query,
            listOf("Host" to "example.amazonaws.com", "X-Amz-Date" to SigV4.amzDate(suiteTime)),
            SigV4.EMPTY_PAYLOAD_SHA256, suiteTime, "us-east-1", "service",
        ).substringAfter("Signature=")

    private fun query(method: String, query: List<Pair<String, String>>) =
        SigV4.presign(
            creds, method, "https://example.amazonaws.com", "example.amazonaws.com", "/", query,
            suiteTime, 3600, "us-east-1", "service", SigV4.EMPTY_PAYLOAD_SHA256,
        ).substringAfter("X-Amz-Signature=")

    private val unreserved = "-._~0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

    @Test
    fun suite_header_signatures() {
        assertEquals("8b1fc7b0b801d4901fad05f9c4fc4e03b281eae6d2c76dbf0f41125612736111", header("GET", emptyList()))
        assertEquals(
            "101cdc0cf98e43034068ef9486aff8f951d3148e01758585139dc7e82201773c",
            header("GET", listOf("Param2" to "value2", "Param1" to "value1")),
        )
        assertEquals("0c41556859f82db9d02dc7251a5dfe69b09dab855b554f595fa446529307263b", header("GET", listOf(unreserved to unreserved)))
        assertEquals("5d9d5cf92ad90c99b2917dc47d7057655c06c17c5a7e5e209abfd40eb8494b56", header("POST", emptyList()))
    }

    @Test
    fun suite_query_signatures() {
        assertEquals("ce8ca25a137650f5f845c84ad625e48d0dcc760fdcf084838cc37ae3b6949fc9", query("GET", emptyList()))
        assertEquals(
            "3a3aa711fe4617c21edc65e4bd52347f9fdcf5708820b544d45c58396c7be5a2",
            query("GET", listOf("Param2" to "value2", "Param1" to "value1")),
        )
        assertEquals("04db9152dd69c5f44303195403320ebd64244c28a702528d33a88bd20f1fcce3", query("GET", listOf(unreserved to unreserved)))
        assertEquals("950ec71e55dfe902a07efcd448d8a6456cabff20e34485f92f8db63835905aca", query("POST", emptyList()))
    }

    @Test
    fun s3_presigned_get_from_the_aws_documentation() {
        val location = S3Location(Endpoint.parse("https://s3.amazonaws.com"), "examplebucket", "us-east-1", false)
        val url = SigV4Authorizer(creds, 86400).url(location, "GET", "test.txt", emptyList(), 1369353600)
        assertEquals(
            "https://examplebucket.s3.amazonaws.com/test.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=" +
                "${creds.accessKey}%2F20130524%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Date=20130524T000000Z&" +
                "X-Amz-Expires=86400&X-Amz-SignedHeaders=host&" +
                "X-Amz-Signature=1b5388b70668d1eab487f815885a9d9a851d07ecda914a4b62eea496decfa888",
            url,
        )
        // rusty-s3's ListObjectsV2 vector for the same bucket and time.
        val list = SigV4Authorizer(creds, 86400).url(
            location, "GET", null, listOf("list-type" to "2", "encoding-type" to "url"), 1369353600,
        )
        assertEquals("6515e44266d35ec8b1c7d96725e1bf9d17cd4144e3b40d047168364183c0f11a", list.substringAfter("X-Amz-Signature="))
        assertEquals(
            "https://examplebucket.s3.amazonaws.com/?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=" +
                "${creds.accessKey}%2F20130524%2Fus-east-1%2Fs3%2Faws4_request&X-Amz-Date=20130524T000000Z&" +
                "X-Amz-Expires=86400&X-Amz-SignedHeaders=host&encoding-type=url&list-type=2&" +
                "X-Amz-Signature=6515e44266d35ec8b1c7d96725e1bf9d17cd4144e3b40d047168364183c0f11a",
            list,
        )
    }

    @Test
    fun uri_encoding() {
        assertEquals("a%20b%2Bc%2F%257E~", SigV4.uriEncode("a b+c/%7E~"))
        assertEquals("a/b%20c", SigV4.uriEncode("a/b c", keepSlash = true))
        assertEquals("%C3%A6", SigV4.uriEncode("æ"))
    }
}
