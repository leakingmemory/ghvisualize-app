package org.radiotube.ghvisualize.shared.s3

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A small S3 imitation behind [HttpTransport]: checks the presigned URLs'
 * shape, keeps objects, pages listings (two keys a page) and URL-encodes
 * keys in listings like AWS does (space as `+`).
 */
class FakeS3(private val baseUrl: String, private val pathPrefix: String) : HttpTransport {
    val objects = mutableMapOf<String, ByteArray>()
    val calls = mutableListOf<String>()

    override fun execute(method: String, url: String, body: ByteArray?, maxResponseBytes: Int): HttpResponse {
        require(url.startsWith(baseUrl)) { url }
        val rest = url.removePrefix(baseUrl)
        val path = rest.substringBefore('?')
        val query = rest.substringAfter('?').split('&').associate { it.substringBefore('=') to formDecode(it.substringAfter('=')) }
        listOf("X-Amz-Algorithm", "X-Amz-Credential", "X-Amz-Date", "X-Amz-Expires", "X-Amz-SignedHeaders", "X-Amz-Signature")
            .forEach { require(it in query) { "$it missing in $url" } }
        require(path.startsWith(pathPrefix)) { path }
        val key = formDecode(path.removePrefix(pathPrefix).replace("+", "%2B"))
        calls += "$method $key"
        return when (method) {
            "PUT" -> { objects[key] = body!!; HttpResponse(200, emptyMap(), ByteArray(0)) }
            "GET" -> if (key.isEmpty()) list(query) else objects[key]?.let { HttpResponse(200, emptyMap(), it) }
                ?: HttpResponse(404, emptyMap(), "<Error><Code>NoSuchKey</Code></Error>".encodeToByteArray())
            "DELETE" -> { objects.remove(key); HttpResponse(204, emptyMap(), ByteArray(0)) }
            else -> error(method)
        }
    }

    private fun list(q: Map<String, String>): HttpResponse {
        require(q["list-type"] == "2" && q["encoding-type"] == "url")
        val all = objects.keys.filter { it.startsWith(q["prefix"] ?: "") }.sorted()
        val start = q["continuation-token"]?.toInt() ?: 0
        val page = all.drop(start).take(2)
        val more = start + 2 < all.size
        val xml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?><ListBucketResult><EncodingType>url</EncodingType>")
            for (k in page) append("<Contents><Key>${formEncode(k).replace("&", "&amp;")}</Key><Size>1</Size></Contents>")
            append("<IsTruncated>$more</IsTruncated>")
            if (more) append("<NextContinuationToken>${start + 2}</NextContinuationToken>")
            append("</ListBucketResult>")
        }
        return HttpResponse(200, emptyMap(), xml.encodeToByteArray())
    }
}

class S3Test {
    @Test
    fun bucket_names_are_cleaned_and_checked() {
        for (ok in listOf("leakingmemory-ghvisualize", "arn:aws:s3:::leakingmemory-ghvisualize", "s3://leakingmemory-ghvisualize/", "  leakingmemory-ghvisualize  ")) {
            assertEquals("leakingmemory-ghvisualize", bucketName(ok), ok)
        }
        for (bad in listOf("My_Bucket", "ab", "-x-bucket", "bucket/path", "https://example.com/b")) {
            assertFailsWith<S3ConfigException>(bad) { bucketName(bad) }
        }
    }

    @Test
    fun endpoints_are_checked() {
        val e = Endpoint.parse(" https://S3.eu-north-1.amazonaws.com/ ")
        assertEquals("s3.eu-north-1.amazonaws.com", e.host)
        assertNull(e.port)
        assertNull(Endpoint.parse("https://x.example.com:443").port)
        assertEquals("minio.example.com:9443", Endpoint.parse("https://minio.example.com:9443").authority)
        assertEquals("localhost:9000", Endpoint.parse("http://localhost:9000").authority)
        val path = assertFailsWith<S3ConfigException> { Endpoint.parse("https://s3.us-east-1.amazonaws.com/leakingmemory-ghvisualize") }
        assertTrue(path.message!!.contains("without a path"))
        assertFailsWith<S3ConfigException> { Endpoint.parse("http://example.com") } // no plain http
        assertFailsWith<S3ConfigException> { Endpoint.parse("s3.amazonaws.com") }
        assertFailsWith<S3ConfigException> { Endpoint.parse("https://user:pw@example.com") }
        assertFailsWith<S3ConfigException> { Endpoint.parse("https://example.com?x=1") }
    }

    @Test
    fun urls_for_both_styles() {
        val vhost = S3Location.of(BucketSettings("https://s3.eu-north-1.amazonaws.com", "eu-north-1", "arn:aws:s3:::my-bucket", false))
        assertEquals("https://my-bucket.s3.eu-north-1.amazonaws.com", vhost.baseUrl)
        assertEquals("/pair/to-ab/x.bin", vhost.path("pair/to-ab/x.bin"))
        val pathStyle = S3Location.of(BucketSettings("http://localhost:9000", "us-east-1", "my-bucket", true))
        assertEquals("http://localhost:9000", pathStyle.baseUrl)
        assertEquals("/my-bucket/a%20b%2Bc.bin", pathStyle.path("a b+c.bin"))
        val secret = "s3cr3t-Value/x"
        val url = SigV4Authorizer(S3Credentials("test-access-key-id", secret)).url(vhost, "PUT", "pair/to-ab/x.bin", emptyList(), 1_800_000_000)
        assertTrue(url.startsWith("https://my-bucket.s3.eu-north-1.amazonaws.com/pair/to-ab/x.bin?"))
        assertTrue("X-Amz-Expires=120" in url && "X-Amz-Signature=" in url)
        assertFalse("s3cr3t" in url)
        assertFalse("s3cr3t" in S3Credentials("test-access-key-id", secret).toString()) // never logged
        assertFalse("s3cr3t" in SigV4Authorizer(S3Credentials("test-access-key-id", secret)).toString())
    }

    @Test
    fun the_store_works_against_an_s3_imitation() {
        val location = S3Location.of(BucketSettings("https://s3.eu-north-1.amazonaws.com", "eu-north-1", "my-bucket", false))
        val fake = FakeS3("https://my-bucket.s3.eu-north-1.amazonaws.com", "/")
        val store = S3Store(location, SigV4Authorizer(S3Credentials("AK", "SK")), fake) { 1_800_000_000 }
        for (k in listOf("p/to-x/a.bin", "p/to-x/b c.bin", "p/to-x/c+d.bin", "p/to-x/e&f.bin", "p/other.bin")) {
            store.put(k, k.encodeToByteArray())
        }
        assertEquals(listOf("p/to-x/a.bin", "p/to-x/b c.bin", "p/to-x/c+d.bin", "p/to-x/e&f.bin"), store.list("p/to-x/"))
        assertContentEquals("p/to-x/b c.bin".encodeToByteArray(), store.get("p/to-x/b c.bin"))
        assertNull(store.get("p/missing"))
        store.delete("p/to-x/a.bin")
        store.delete("p/to-x/a.bin") // missing: fine
        assertEquals(3, store.list("p/to-x/").size)
        assertEquals("The bucket works: write, list, read and delete succeeded.", store.testConnection("p", "0011"))
    }

    @Test
    fun failures_say_what_and_which_region() {
        val body = "<Error><Code>PermanentRedirect</Code><Message>…</Message></Error>"
        val e = s3Error("listing the bucket", 301, body, "us-east-2").message!!
        assertTrue("PermanentRedirect" in e && "set Region to us-east-2" in e && "https://s3.us-east-2.amazonaws.com" in e, e)
        assertEquals(
            "listing the bucket: HTTP 403 AccessDenied",
            s3Error("listing the bucket", 403, "<Error><Code>AccessDenied</Code></Error>", "us-east-2").message,
        )
        val location = S3Location.of(BucketSettings("https://s3.eu-north-1.amazonaws.com", "eu-north-1", "my-bucket", false))
        val denied = object : HttpTransport {
            override fun execute(method: String, url: String, body: ByteArray?, maxResponseBytes: Int) =
                HttpResponse(403, emptyMap(), "<Error><Code>AccessDenied</Code></Error>".encodeToByteArray())
        }
        val store = S3Store(location, SigV4Authorizer(S3Credentials("AK", "SK")), denied) { 1_800_000_000 }
        val err = assertFailsWith<S3Exception> { store.put("k", ByteArray(1)) }
        assertEquals("uploading to the bucket: HTTP 403 AccessDenied", err.message)
        assertEquals(403, err.status)
    }

    @Test
    fun listings_decode_keys_and_entities() {
        val xml = "<ListBucketResult><EncodingType>url</EncodingType><Contents><Key>a+b%2Bc%26d</Key></Contents>" +
            "<Contents><Key>x</Key></Contents><IsTruncated>false</IsTruncated></ListBucketResult>"
        val r = ListResult.parse(xml)
        assertEquals(listOf("a b+c&d", "x"), r.keys)
        assertNull(r.nextToken)
        val plain = ListResult.parse("<ListBucketResult><Contents><Key>a&amp;b+c</Key></Contents><IsTruncated>true</IsTruncated><NextContinuationToken>t</NextContinuationToken></ListBucketResult>")
        assertEquals(listOf("a&b+c"), plain.keys)
        assertEquals("t", plain.nextToken)
        assertFailsWith<S3Exception> { ListResult.parse("<ListBucketResult><IsTruncated>true</IsTruncated></ListBucketResult>") }
    }
}
