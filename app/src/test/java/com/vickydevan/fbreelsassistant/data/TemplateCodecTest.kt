package com.vickydevan.fbreelsassistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateCodecTest {

    @Test
    fun `round trip keeps order and content`() {
        val templates = listOf(
            CommentTemplate("id-1", "Keren banget!"),
            CommentTemplate("id-2", "Sumbernya dari mana?"),
        )
        assertEquals(templates, TemplateCodec.decode(TemplateCodec.encode(templates)))
    }

    @Test
    fun `malformed json yields empty list`() {
        assertEquals(emptyList<CommentTemplate>(), TemplateCodec.decode("not json"))
        assertEquals(emptyList<CommentTemplate>(), TemplateCodec.decode("{\"a\":1}"))
    }

    @Test
    fun `blank entries are dropped`() {
        val raw = """[{"id":"1","text":"  "},{"id":"","text":"hello"},{"id":"2","text":"world"}]"""
        assertEquals(listOf(CommentTemplate("2", "world")), TemplateCodec.decode(raw))
    }

    @Test
    fun `duplicate ids are collapsed`() {
        val raw = """[{"id":"1","text":"first"},{"id":"1","text":"second"}]"""
        val decoded = TemplateCodec.decode(raw)
        assertEquals(1, decoded.size)
        assertEquals("first", decoded.first().text)
    }

    @Test
    fun `null input decodes to empty`() {
        assertTrue(TemplateCodec.decode(null).isEmpty())
    }
}
