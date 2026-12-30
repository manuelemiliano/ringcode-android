package com.example

import com.example.data.model.CallSignalRequest
import com.example.data.model.SignalPayloadDto
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
  private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

  @Test
  fun answerSignalSerializesToExpectedLaravelSchema() {
    val adapter = moshi.adapter(CallSignalRequest::class.java)
    val req = CallSignalRequest(
      type = "answer",
      payload = SignalPayloadDto(type = "answer", sdp = "v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\n")
    )
    val json = adapter.toJson(req)
    assertTrue(json.contains("\"type\":\"answer\""))
    assertTrue(json.contains("\"payload\":{"))
    assertTrue(json.contains("\"sdp\":\"v=0\\r\\no=- 1 2 IN IP4 127.0.0.1\\r\\n\""))
    assertFalse(json.contains("sdpMid"))
    assertFalse(json.contains("candidate"))
  }

  @Test
  fun iceCandidateSignalSerializesToExpectedLaravelSchema() {
    val adapter = moshi.adapter(CallSignalRequest::class.java)
    val req = CallSignalRequest(
      type = "ice-candidate",
      payload = SignalPayloadDto(candidate = "candidate:1 1 udp 2122260223 192.168.16.101 50000 typ host", sdpMid = "0", sdpMLineIndex = 0)
    )
    val json = adapter.toJson(req)
    assertTrue(json.contains("\"type\":\"ice-candidate\""))
    assertTrue(json.contains("\"candidate\":\"candidate:1 1 udp"))
    assertTrue(json.contains("\"sdpMid\":\"0\""))
    assertTrue(json.contains("\"sdpMLineIndex\":0"))
    assertFalse(json.contains("\"sdp\":"))
  }
}
