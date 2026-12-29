package io.saul.teslahitch.service

import io.saul.teslahitch.service.oauth.TeslaApiLocale
import io.saul.teslahitch.service.oauth.TeslaOAuthService
import org.junit.jupiter.api.BeforeEach
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withServerError
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestTemplate
import kotlin.test.Test
import kotlin.test.assertEquals

class TeslaProxyClientTest {

    private val proxyUrl = "https://proxy.test:4443"
    private val fleetUrl = TeslaApiLocale.NAAP.url
    private val vin = "TESTVIN"

    private lateinit var tesla: MockRestServiceServer
    private lateinit var client: TeslaProxyClient

    @BeforeEach
    fun setUp() {
        val oAuthService = mock(TeslaOAuthService::class.java)
        `when`(oAuthService.getAccessToken()).thenReturn("test-token")
        val restTemplate = RestTemplate()
        tesla = MockRestServiceServer.createServer(restTemplate)
        client = TeslaProxyClient(oAuthService, restTemplate, proxyUrl, "NAAP")
    }

    @Test
    fun `wake_up goes to the Fleet API with a JSON body`() {
        tesla.expect(requestTo("$fleetUrl/api/1/vehicles/$vin/wake_up"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "Bearer test-token"))
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andExpect(content().string("{}"))
            .andRespond(withSuccess("""{"response": {"state": "waking"}}""", MediaType.APPLICATION_JSON))

        val response = client.sendCommand(vin, "wake_up")

        assertEquals(HttpStatus.OK, response.statusCode)
        assertEquals("""{"response": {"state": "waking"}}""", response.body)
        tesla.verify()
    }

    @Test
    fun `a failed wake_up returns 502`() {
        tesla.expect(requestTo("$fleetUrl/api/1/vehicles/$vin/wake_up")).andRespond(withServerError())

        assertEquals(HttpStatus.BAD_GATEWAY, client.sendCommand(vin, "wake_up").statusCode)
        tesla.verify()
    }

    @Test
    fun `other commands still go through the signing proxy`() {
        tesla.expect(requestTo("$proxyUrl/api/1/vehicles/$vin/command/set_charge_limit"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(content().string("""{"percent": 80}"""))
            .andRespond(withSuccess("""{"response": {"result": true}}""", MediaType.APPLICATION_JSON))

        assertEquals(HttpStatus.OK, client.sendCommand(vin, "set_charge_limit", """{"percent": 80}""").statusCode)
        tesla.verify()
    }
}
