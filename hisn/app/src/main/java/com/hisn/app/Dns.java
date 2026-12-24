package com.hisn.app;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** The small part of the DNS wire format that the filter needs. */
final class Dns {
    static final int A = 1;
    static final int AAAA = 28;
    static final int NOERROR = 0;
    static final int SERVFAIL = 2;
    static final int NXDOMAIN = 3;

    static final class Query {
        final byte[] raw;
        final String host;
        final int type;
        /** End of the question section, which starts at byte 12. */
        final int end;

        Query(byte[] raw, String host, int type, int end) {
            this.raw = raw;
            this.host = host;
            this.type = type;
            this.end = end;
        }
    }

    private Dns() {}

    /** Returns null for anything that is not a plain query with exactly one question. */
    static Query parse(byte[] m) {
        if (m.length < 17 || (m[2] & 0x80) != 0 || u16(m, 4) != 1) return null;
        StringBuilder host = new StringBuilder();
        int p = 12;
        while (p < m.length && m[p] != 0) {
            int len = m[p] & 0xff;
            if (len > 63 || p + 1 + len >= m.length) return null;
            if (host.length() > 0) host.append('.');
            host.append(new String(m, p + 1, len, StandardCharsets.ISO_8859_1));
            p += 1 + len;
        }
        if (p + 5 > m.length) return null;
        return new Query(m, host.toString(), u16(m, p + 1), p + 5);
    }

    /** An answer to q without any records. */
    static byte[] empty(Query q, int rcode) {
        byte[] r = Arrays.copyOf(q.raw, q.end);
        r[2] = (byte) (0x80 | (q.raw[2] & 0x79)); // response, same opcode and RD
        r[3] = (byte) (0x80 | rcode);
        Arrays.fill(r, 6, 12, (byte) 0);
        return r;
    }

    /** The same question as q, asked about another host. */
    static byte[] ask(Query q, String host) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(q.raw, 0, 2);
        o.write(new byte[] {1, 0, 0, 1, 0, 0, 0, 0, 0, 0}, 0, 10);
        for (String label : host.split("\\.")) {
            o.write(label.length());
            o.write(label.getBytes(StandardCharsets.US_ASCII), 0, label.length());
        }
        o.write(new byte[] {0, 0, (byte) q.type, 0, 1}, 0, 5);
        return o.toByteArray();
    }

    /** Answers q with the address records found in reply, which was about another host. */
    static byte[] readdress(Query q, byte[] reply) {
        ByteArrayOutputStream records = new ByteArrayOutputStream();
        int count = 0;
        try {
            int p = skipName(reply, 12) + 4;
            for (int i = u16(reply, 6); i > 0; i--) {
                p = skipName(reply, p);
                int end = p + 10 + u16(reply, p + 8);
                if (end > reply.length) return empty(q, SERVFAIL);
                if (u16(reply, p) == q.type) {
                    records.write(0xc0);
                    records.write(12);
                    records.write(reply, p, end - p);
                    count++;
                }
                p = end;
            }
        } catch (IndexOutOfBoundsException e) {
            return empty(q, SERVFAIL);
        }
        byte[] head = empty(q, reply[3] & 0x0f);
        head[7] = (byte) count;
        return ByteBuffer.allocate(head.length + records.size())
            .put(head).put(records.toByteArray()).array();
    }

    /** Whether reply settles query; a server that failed or refused leaves it open. */
    static boolean answers(byte[] query, byte[] reply) {
        if (reply.length < 12 || reply[0] != query[0] || reply[1] != query[1]
            || (reply[2] & 0x80) == 0) return false;
        int rcode = reply[3] & 0x0f;
        return rcode == NOERROR || rcode == NXDOMAIN;
    }

    private static int skipName(byte[] m, int p) {
        while (m[p] != 0) {
            if ((m[p] & 0xc0) == 0xc0) return p + 2;
            p += 1 + (m[p] & 0xff);
        }
        return p + 1;
    }

    private static int u16(byte[] b, int i) {
        return (b[i] & 0xff) << 8 | (b[i + 1] & 0xff);
    }
}
