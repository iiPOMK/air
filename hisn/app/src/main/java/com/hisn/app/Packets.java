package com.hisn.app;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Reads and builds the IPv4 packets that cross the VPN interface. */
final class Packets {
    static final int TCP = 6;
    static final int UDP = 17;

    private Packets() {}

    /** Transport protocol of a whole, unfragmented IPv4 packet, or -1. */
    static int protocol(byte[] p) {
        if (p.length < 20 || (p[0] >> 4) != 4) return -1;
        int ihl = ihl(p);
        if (ihl < 20 || u16(p, 2) != p.length || (u16(p, 6) & 0x3fff) != 0) return -1;
        int proto = p[9] & 0xff;
        return p.length >= ihl + (proto == TCP ? 20 : 8) ? proto : -1;
    }

    static int destinationPort(byte[] p) {
        return u16(p, ihl(p) + 2);
    }

    static byte[] udpPayload(byte[] p) {
        return Arrays.copyOfRange(p, ihl(p) + 8, p.length);
    }

    /** A UDP packet from the destination of request back to its sender. */
    static byte[] udpReply(byte[] request, byte[] payload) {
        int t = ihl(request);
        ByteBuffer b = replyHeader(request, UDP, 8 + payload.length);
        b.putShort((short) u16(request, t + 2)).putShort((short) u16(request, t));
        b.putShort((short) (8 + payload.length)).putShort((short) 0).put(payload);
        int sum = transportChecksum(b.array(), UDP);
        b.putShort(26, (short) (sum == 0 ? 0xffff : sum));
        return b.array();
    }

    /** Refuses a TCP connection so that the app fails at once; null if there is nothing to refuse. */
    static byte[] tcpReset(byte[] request) {
        int t = ihl(request);
        if ((request[t + 13] & 0x3f) != 0x02) return null; // SYN only
        ByteBuffer b = replyHeader(request, TCP, 20);
        b.putShort((short) u16(request, t + 2)).putShort((short) u16(request, t));
        b.putInt(0).putInt(ByteBuffer.wrap(request).getInt(t + 4) + 1);
        b.put((byte) 0x50).put((byte) 0x14).putShort((short) 0).putInt(0); // RST, ACK
        b.putShort(36, (short) transportChecksum(b.array(), TCP));
        return b.array();
    }

    private static ByteBuffer replyHeader(byte[] request, int proto, int length) {
        ByteBuffer b = ByteBuffer.allocate(20 + length);
        b.put((byte) 0x45).put((byte) 0).putShort((short) (20 + length));
        b.putShort((short) 0).putShort((short) 0x4000); // don't fragment
        b.put((byte) 64).put((byte) proto).putShort((short) 0);
        b.put(request, 16, 4).put(request, 12, 4);
        b.putShort(10, (short) fold(sum(b.array(), 0, 20)));
        return b;
    }

    private static int transportChecksum(byte[] p, int proto) {
        return fold(sum(p, 12, p.length) + proto + p.length - 20);
    }

    static long sum(byte[] b, int from, int to) {
        long s = 0;
        for (int i = from; i < to; i += 2) {
            s += (b[i] & 0xff) << 8 | (i + 1 < to ? b[i + 1] & 0xff : 0);
        }
        return s;
    }

    private static int fold(long s) {
        while (s >> 16 != 0) s = (s & 0xffff) + (s >> 16);
        return (int) ~s & 0xffff;
    }

    private static int ihl(byte[] p) {
        return (p[0] & 0x0f) * 4;
    }

    private static int u16(byte[] b, int i) {
        return (b[i] & 0xff) << 8 | (b[i + 1] & 0xff);
    }
}
