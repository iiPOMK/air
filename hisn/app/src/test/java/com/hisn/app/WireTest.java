package com.hisn.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.junit.Test;

public class WireTest {
    private static byte[] hex(String s) {
        s = s.replace(" ", "");
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    /** www.google.com, type A, recursion desired. */
    private static final byte[] QUERY =
        hex("abcd 0100 0001 0000 0000 0000 03777777 06676f6f676c65 03636f6d 00 0001 0001");

    private static byte[] ip(int proto, byte[] transport) throws Exception {
        return ByteBuffer.allocate(20 + transport.length)
            .put(hex("4500")).putShort((short) (20 + transport.length)).put(hex("0000 4000 40"))
            .put((byte) proto).putShort((short) 0)
            .put(InetAddress.getByName("10.111.222.1").getAddress())
            .put(InetAddress.getByName("10.111.222.2").getAddress())
            .put(transport).array();
    }

    private static void assertChecksum(byte[] p) {
        assertEquals(0, Packets.sum(p, 0, 20) % 0xffff);
        assertEquals(0, (Packets.sum(p, 12, p.length) + p[9] + p.length - 20) % 0xffff);
    }

    @Test
    public void parsesQuery() {
        Dns.Query q = Dns.parse(QUERY);
        assertEquals("www.google.com", q.host);
        assertEquals(Dns.A, q.type);
        assertEquals(QUERY.length, q.end);
    }

    @Test
    public void rejectsBrokenQueries() {
        for (int n = 0; n < QUERY.length; n++) assertNull("" + n, Dns.parse(Arrays.copyOf(QUERY, n)));
    }

    @Test
    public void refusesWithNxdomain() {
        byte[] r = Dns.empty(Dns.parse(QUERY), Dns.NXDOMAIN);
        assertArrayEquals(hex("abcd 8183 0001 0000 0000 0000"), Arrays.copyOf(r, 12));
        assertEquals(QUERY.length, r.length);
        assertTrue(Dns.answers(QUERY, r));
        assertFalse(Dns.answers(QUERY, Dns.empty(Dns.parse(QUERY), Dns.SERVFAIL)));
        assertFalse(Dns.answers(QUERY, QUERY));
    }

    @Test
    public void rewritesSafeSearchAnswer() {
        Dns.Query q = Dns.parse(QUERY);
        byte[] ask = Dns.ask(q, "forcesafesearch.google.com");
        assertEquals("forcesafesearch.google.com", Dns.parse(ask).host);
        // The reply holds a CNAME, which must be dropped, and one A record.
        byte[] records = hex("c00c 0005 0001 0000003c 0002 c00c  c00c 0001 0001 0000003c 0004 d8ef2678");
        byte[] reply = Arrays.copyOf(ask, ask.length + records.length);
        System.arraycopy(records, 0, reply, ask.length, records.length);
        reply[2] = (byte) 0x81;
        reply[3] = (byte) 0x80;
        reply[7] = 2;
        byte[] r = Dns.readdress(q, reply);
        assertArrayEquals(hex("abcd 8180 0001 0001 0000 0000"), Arrays.copyOf(r, 12));
        assertArrayEquals(hex("c00c 0001 0001 0000003c 0004 d8ef2678"),
            Arrays.copyOfRange(r, QUERY.length, r.length));
        assertEquals(Dns.SERVFAIL, Dns.readdress(q, Arrays.copyOf(reply, reply.length - 3))[3] & 15);
    }

    @Test
    public void buildsUdpReply() throws Exception {
        byte[] udp = ByteBuffer.allocate(8 + QUERY.length).putShort((short) 40000)
            .putShort((short) 53).putShort((short) (8 + QUERY.length)).putShort((short) 0)
            .put(QUERY).array();
        byte[] request = ip(Packets.UDP, udp);
        assertEquals(Packets.UDP, Packets.protocol(request));
        assertEquals(53, Packets.destinationPort(request));
        assertArrayEquals(QUERY, Packets.udpPayload(request));
        for (byte[] payload : new byte[][] {{1, 2, 3}, {1, 2, 3, 4}}) {
            byte[] reply = Packets.udpReply(request, payload);
            assertChecksum(reply);
            assertEquals(40000, Packets.destinationPort(reply));
            assertArrayEquals(payload, Packets.udpPayload(reply));
            assertArrayEquals(Arrays.copyOfRange(request, 12, 16), Arrays.copyOfRange(reply, 16, 20));
        }
    }

    @Test
    public void refusesTcp() throws Exception {
        byte[] syn = ip(Packets.TCP, hex("9c40 01bb 00000009 00000000 5002 ffff 0000 0000"));
        byte[] rst = Packets.tcpReset(syn);
        assertNotNull(rst);
        assertChecksum(rst);
        assertEquals(10, ByteBuffer.wrap(rst).getInt(28));
        syn[33] = 0x10; // a plain ACK needs no answer
        assertNull(Packets.tcpReset(syn));
    }

    @Test
    public void ignoresOtherTraffic() {
        assertEquals(-1, Packets.protocol(new byte[0]));
        assertEquals(-1, Packets.protocol(hex("6000000000000000000000000000000000000000")));
    }
}
