package com.example.engine

import com.example.engine.autocolab.GradioEventParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GradioEventParserTest {
    @Test
    fun `extracts generated image url after heartbeat events`() {
        val body = """event: heartbeat
data: null

event: complete
data: [{"path":"/tmp/result.webp","url":"https://space.hf.space/gradio_api/file=/tmp/result.webp","orig_name":"result.webp"}]

"""
        assertEquals(
            "https://space.hf.space/gradio_api/file=/tmp/result.webp",
            GradioEventParser.resultUrlFromSse(body)
        )
    }

    @Test
    fun `returns no url when generation ends with an error`() {
        val body = """event: heartbeat
data: null

event: error
data: null

"""
        assertNull(GradioEventParser.resultUrlFromSse(body))
    }

    @Test
    fun `ignores non terminal file data`() {
        val body = """event: progress
data: {"url":"https://space.hf.space/intermediate.webp"}

"""
        assertNull(GradioEventParser.resultUrlFromSse(body))
    }
    @Test
    fun `extracts generated image url from CRLF server events`() {
        val body = "event: complete\r\ndata: [{\"url\":\"https://space.hf.space/result.webp\"}]\r\n\r\n"
        assertEquals("https://space.hf.space/result.webp", GradioEventParser.resultUrlFromSse(body))
    }


    @Test
    fun `returns a provider error message without treating it as retryable image output`() {
        val body = """event: error
data: "Provider unavailable"

"""
        assertEquals("Provider unavailable", GradioEventParser.errorMessageFromSse(body))
        assertNull(GradioEventParser.resultUrlFromSse(body))
    }

    @Test
    fun `provides useful generic text when provider omits error details`() {
        val body = """event: error
data: null

"""
        val message = GradioEventParser.errorMessageFromSse(body)
        org.junit.Assert.assertTrue(message?.contains("no error details") == true)
    }

}
