package com.trevorism.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.trevorism.model.LockedBounty
import org.junit.jupiter.api.Test

import java.nio.charset.StandardCharsets

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class EscrowBoardTest {

    static final ObjectMapper MAPPER = new ObjectMapper()
    static final String ITEM_ID = "7819894726066206109"
    static final String TX = "4f90bac2ba2548f53d0f944627e6739eaa7488352b4f3407c83e91a736bc0a53"

    static class CannedBoard extends EscrowBoard {
        final String answer
        final List<String> asked = []

        CannedBoard(String answer) {
            super("https://escrow.invalid")
            this.answer = answer
        }

        @Override
        protected String fetch(String address) {
            asked << address
            return answer
        }
    }

    static Map open(Map extras = [:]) {
        return [utxo: [txHash: TX, outputIndex: 0], lovelace: 100000000, funderKeyHash: "cbf1187a", feedName: "work:${ITEM_ID}".toString(),
                required: "resolved", deadline: 1801267200000L, openedAt: 1798600000000L, expired: false] + extras
    }

    static String listing(Map... bounties) {
        return MAPPER.writeValueAsString(bounties.toList())
    }

    @Test
    void theBountiesOnAnItemAreReadFromTheBoardForTheNetworkAskedAbout() {
        CannedBoard board = new CannedBoard(listing(open()))

        List<LockedBounty> locked = board.lockedOn(ITEM_ID, "preprod")

        assertEquals(["https://escrow.invalid/api/bounty?network=preprod"], board.asked)
        assertEquals(1, locked.size())
        assertEquals(TX, locked[0].txHash)
        assertEquals(0, locked[0].outputIndex)
        assertEquals(100000000G, locked[0].lovelace)
        assertEquals(1801267200000L, locked[0].deadline)
        assertEquals(1798600000000L, locked[0].openedAt)
        assertEquals(false, locked[0].expired)
    }

    @Test
    void bountiesOnOtherFeedsOrOutcomesAreLeftOut() {
        List<LockedBounty> locked = new CannedBoard(listing(open(feedName: "work:1"), open(feedName: "testsuite:acceptance"),
                open(required: "pass"), open(utxo: [txHash: TX, outputIndex: 3]))).lockedOn(ITEM_ID, "preprod")

        assertEquals([3], locked*.outputIndex)
    }

    @Test
    void aRewardBeyondALongIsReadExactly() {
        List<LockedBounty> locked = new CannedBoard(listing(open(lovelace: new BigInteger("45000000000000000000")))).lockedOn(ITEM_ID, "preprod")

        assertEquals(new BigInteger("45000000000000000000"), locked[0].lovelace)
    }

    @Test
    void aNetworkNameIsCheckedBeforeEscrowIsAsked() {
        CannedBoard board = new CannedBoard(listing())

        assertThrows(IllegalArgumentException) { board.lockedOn(ITEM_ID, "preprod&network=mainnet") }
        assertThrows(IllegalArgumentException) { board.lockedOn(ITEM_ID, null) }
        assertTrue(board.asked.isEmpty())
    }

    @Test
    void anAnswerThatIsNotAListIsAnUpstreamFailure() {
        assertThrows(IllegalStateException) { new CannedBoard('{"message":"Internal Server Error"}').lockedOn(ITEM_ID, "preprod") }
        assertThrows(IllegalStateException) { new CannedBoard('<html></html>').lockedOn(ITEM_ID, "preprod") }
        assertThrows(IllegalStateException) { new CannedBoard('').lockedOn(ITEM_ID, "preprod") }
    }

    @Test
    void theBoardIsReadOverHttp() {
        List<String> paths = []
        HttpServer server = answering(200, listing(open()), paths)
        try {
            List<LockedBounty> locked = new EscrowBoard("http://127.0.0.1:${server.address.port}").lockedOn(ITEM_ID, "preprod")

            assertEquals(1, locked.size())
            assertEquals(["/api/bounty?network=preprod"], paths)
        } finally {
            server.stop(0)
        }
    }

    @Test
    void aFailingBoardSaysWhatItAnswered() {
        HttpServer server = answering(503, "unavailable", [])
        try {
            IllegalStateException thrown = assertThrows(IllegalStateException) {
                new EscrowBoard("http://127.0.0.1:${server.address.port}").lockedOn(ITEM_ID, "preprod")
            }
            assertTrue(thrown.message.contains("503"), thrown.message)
        } finally {
            server.stop(0)
        }
    }

    @Test
    void anUnreachableBoardSaysSo() {
        IllegalStateException thrown = assertThrows(IllegalStateException) {
            new EscrowBoard("http://127.0.0.1:1").lockedOn(ITEM_ID, "preprod")
        }
        assertTrue(thrown.message.contains("Could not reach escrow"), thrown.message)
    }

    static HttpServer answering(int status, String body, List<String> paths) {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { HttpExchange exchange ->
            paths << exchange.requestURI.toString()
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(status, bytes.length)
            exchange.responseBody.withStream { OutputStream out -> out.write(bytes) }
        }
        server.start()
        return server
    }
}
