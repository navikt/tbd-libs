package com.github.navikt.tbd_libs.spedisjon

import com.github.navikt.tbd_libs.azure.AzureToken
import com.github.navikt.tbd_libs.azure.AzureTokenProvider
import com.github.navikt.tbd_libs.mock.MockHttpResponse
import com.github.navikt.tbd_libs.mock.bodyAsString
import com.github.navikt.tbd_libs.result_object.Result
import com.github.navikt.tbd_libs.result_object.ok
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.intellij.lang.annotations.Language
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import tools.jackson.databind.introspect.DefaultAccessorNamingStrategy
import tools.jackson.module.kotlin.jacksonMapperBuilder
import java.net.http.HttpClient
import java.time.LocalDateTime
import java.util.*
import kotlin.jvm.optionals.getOrNull

class SpedisjonClientTest {
    private companion object {
        private val objectMapper =
            jacksonMapperBuilder()
                .accessorNaming(DefaultAccessorNamingStrategy.Provider().withFirstCharAcceptance(true, true))
                .build()
    }

    @Test
    fun `hent melding`() {
        val (spedisjonClient, httpClient) = mockClient(okResponse)

        val response = spedisjonClient.hentMelding(UUID.randomUUID())
        response as Result.Ok
        verifiserGET(httpClient)
        assertEquals("ny_søknad", response.value.type)
        assertEquals("fnr", response.value.fnr)
        assertEquals(emptyList<UUID>(), response.value.aliaser)
    }

    @Test
    fun `hent melding - feil`() {
        val (spedisjonClient, httpClient) = mockClient(errorResponse, 404)
        val result = spedisjonClient.hentMelding(UUID.randomUUID())
        result as Result.Error
        assertEquals("Feil fra Spedisjon (http 404): noe gikk galt", result.error)
        assertNull(result.cause)
        verifiserGET(httpClient)
    }

    @Test
    fun `hent meldinger`() {
        val (spedisjonClient, httpClient) = mockClient(okMeldingerResponse)

        val response = spedisjonClient.hentMeldinger(listOf(UUID.randomUUID()))
        response as Result.Ok
        verifiserGET(httpClient)
        assertEquals(1, response.value.meldinger.size)

        response.value.meldinger.single().also { melding ->
            assertEquals("ny_søknad", melding.type)
            assertEquals("fnr", melding.fnr)
            assertEquals(listOf(alias), melding.aliaser)
        }
    }

    @Test
    fun `hent meldinger - feil`() {
        val (spedisjonClient, httpClient) = mockClient(errorResponse, 404)

        val response = spedisjonClient.hentMeldinger(listOf(UUID.randomUUID()))
        response as Result.Error
        verifiserGET(httpClient)
        assertEquals("Feil fra Spedisjon (http 404): noe gikk galt", response.error)
        assertNull(response.cause)
    }

    private fun mockClient(
        response: String,
        statusCode: Int = 200,
    ): Pair<SpedisjonClient, HttpClient> {
        val httpClient =
            mockk<HttpClient> {
                every {
                    send<String>(any(), any())
                } returns MockHttpResponse(response, statusCode)
            }
        val tokenProvider =
            object : AzureTokenProvider {
                override fun onBehalfOfToken(
                    scope: String,
                    token: String,
                ): Result<AzureToken> = AzureToken("on_behalf_of_token", LocalDateTime.now()).ok()

                override fun bearerToken(scope: String): Result<AzureToken> = AzureToken("bearer_token", LocalDateTime.now()).ok()
            }
        val spedisjonClient = SpedisjonClient(httpClient, objectMapper, tokenProvider)
        return spedisjonClient to httpClient
    }

    fun verifiserPOST(httpClient: HttpClient) {
        verifiserRequestMethod(httpClient, "POST")
    }

    fun verifiserGET(httpClient: HttpClient) {
        verifiserRequestMethod(httpClient, "GET")
    }

    fun verifiserRequestMethod(
        httpClient: HttpClient,
        method: String,
    ) {
        verify {
            httpClient.send<String>(
                match { request ->
                    request.method().uppercase() == method.uppercase()
                },
                any(),
            )
        }
    }

    fun verifiserRequestHeader(
        httpClient: HttpClient,
        headerName: String,
        verifisering: (String?) -> Boolean,
    ) {
        verify {
            httpClient.send<String>(
                match { request ->
                    verifisering(request.headers().firstValue(headerName).getOrNull())
                },
                any(),
            )
        }
    }

    private fun verifiserRequestBody(
        httpClient: HttpClient,
        verifisering: (body: JsonNode) -> Boolean,
    ) {
        verify {
            httpClient.send<String>(
                match { request ->
                    verifisering(objectMapper.readTree(request.bodyAsString()))
                },
                any(),
            )
        }
    }

    @Language("JSON")
    private val errorResponse = """{
  "type": "urn:error:internal_error",
  "title": "Internal Server Error",
  "status": 500,
  "detail": "noe gikk galt",
  "instance": "/melding",
  "callId": "${UUID.randomUUID()}",
  "stacktrace": null
}"""

    @Language("JSON")
    private val okResponse = """{
  "type": "ny_søknad",
  "fnr": "fnr",
  "internDokumentId": "${UUID.randomUUID()}",
  "eksternDokumentId": "${UUID.randomUUID()}",
  "duplikatkontroll": "unik_nøkkel",
  "jsonBody": "{ \"id\": \"${UUID.randomUUID()}\", \"status\": \"NY\" }"
}"""

    private val alias = UUID.randomUUID()

    @Language("JSON")
    private val okMeldingerResponse = """{
        "meldinger": [ 
            {
              "type": "ny_søknad",
              "fnr": "fnr",
              "internDokumentId": "${UUID.randomUUID()}",
              "eksternDokumentId": "${UUID.randomUUID()}",
              "duplikatkontroll": "unik_nøkkel",
              "jsonBody": "{ \"id\": \"${UUID.randomUUID()}\", \"status\": \"NY\" }",
              "aliaser": ["$alias"]
            }
        ]
}"""
}
