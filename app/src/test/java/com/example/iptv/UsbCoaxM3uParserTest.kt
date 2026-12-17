package com.example.iptv

import com.example.data.model.IptvSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbCoaxM3uParserTest {

    @Test
    fun parseM3u_usbCoaxRelativeAndAbsoluteStreams_resolveCleanly() {
        val sampleM3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="coax-503028615-3" tvg-chno="11.1" group-title="USB Coax ATSC",PBS HD
            http://192.168.1.42:8765/api/dvr/usb-tuner/stream?mode=dvb&adapter=0&freq=503028615&sid=3&format=ts
            #EXTINF:-1 tvg-id="coax-analog-1" tvg-chno="3" group-title="USB Coax Analog RF",Antenna Ch 3
            /api/dvr/usb-tuner/stream?mode=analog&dev=%2Fdev%2Fvideo0&format=ts
        """.trimIndent()

        val parsed = IptvPlaylistParser.parseM3u(
            rawContent = sampleM3u,
            sourceId = "src_usb_test",
            sourceName = "USB Coax Antenna",
            sourceType = IptvSourceType.USB_COAX,
            originalUrl = "http://192.168.1.42:8765/api/dvr/usb-tuner/playlist.m3u?id=pl_1"
        )

        assertEquals(2, parsed.channels.size)
        val pbs = parsed.channels[0]
        assertEquals("PBS HD", pbs.name)
        assertEquals("11.1", pbs.channelNumber)
        assertEquals(IptvSourceType.USB_COAX, pbs.sourceType)
        assertEquals("USB Coax HD", pbs.toPlayableMediaItem().codecBadge)

        val analog = parsed.channels[1]
        assertEquals("Antenna Ch 3", analog.name)
        assertEquals("3", analog.channelNumber)
        assertTrue(analog.streamUrl.startsWith("http://192.168.1.42:8765/api/dvr/usb-tuner/stream"))
        assertTrue(analog.hasPlayableStream)
        assertEquals("USB Coax", analog.toPlayableMediaItem().codecBadge)
    }
}
