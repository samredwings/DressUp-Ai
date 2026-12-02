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

}
