package com.pellx.dictation;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Edge speech protocol token, ported from node-edge-tts 1.2.12 (MIT). */
final class EdgeToken {
    static final String CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4";
    static final String CHROMIUM_VERSION = "143.0.3650.75";
    static final String VERSION = "2-" + CHROMIUM_VERSION;
    private static final String PREFIX = "Copyright (C) Microsoft Corporation. All rights reserved.";
    private static final long WINDOWS_EPOCH = 11644473600L;
    private static final int[][] COEFFICIENTS = {
        {0xE82E91B1, 0xB32700D0}, {0x44DE24C6, 0x88DFF51D},
        {0x3BEB65BC, 0x29514038}, {0xC89C5933, 0xB328CBDF},
        {0x8D1EC211, 0xD405B4D5}, {0x314EF5D5, 0x26E55F3C},
        {0xE92491B1, 0x607801C6}, {0xF0A5B9D5, 0x82B2C1FB},
        {0x06064CF3, 0xFA51A3DA}, {0xDA79FA60, 0x207CC464},
        {0xBED20560, 0x3C3C74F3}, {0x89F9C9F8, 0xD2D14B61},
        {0x35FA38C6, 0xBB04A2C1}, {0xCB49E3C6, 0xC5626167}
    };

    private EdgeToken() {}

    static String generate(long unixSeconds) throws NoSuchAlgorithmException {
        long epochSeconds = Math.floorDiv(unixSeconds, 300) * 300 + WINDOWS_EPOCH;
        epochSeconds -= Math.floorMod(epochSeconds, 300L);
        byte[] data = Long.toString(epochSeconds * 10000000L)
            .concat(CLIENT_TOKEN).getBytes(StandardCharsets.US_ASCII);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(PREFIX.getBytes(StandardCharsets.US_ASCII));
        byte[] sha = digest.digest(data);
        return hex(cs64Digest(data, sha)) + "-" + hex(sha);
    }

    private static int rol16(int value) {
        return (value << 16) | (value >>> 16);
    }

    private static byte[] cs64Digest(byte[] data, byte[] sha) {
        ByteBuffer hash = ByteBuffer.wrap(sha).order(ByteOrder.LITTLE_ENDIAN);
        int keyA = hash.getInt(0) | 1;
        int keyB = hash.getInt(4) | 1;
        int[] factors = {keyA * 0x82893933, keyB * 0x82893933};
        int count = COEFFICIENTS.length + ((data.length + 1 + 7) / 8) * 2;
        int[] terms = new int[count];
        int[] offsets = new int[count];
        for (int i = 0; i < COEFFICIENTS.length; i++) {
            terms[i] = COEFFICIENTS[i][0] * factors[i % 2];
            offsets[i] = COEFFICIENTS[i][1];
        }
        ByteBuffer padded = ByteBuffer.allocate(((data.length + 1 + 7) / 8) * 8)
            .order(ByteOrder.LITTLE_ENDIAN);
        padded.position(1);
        padded.put(data);
        for (int i = 0; i < padded.capacity() / 4; i++) {
            int word = padded.getInt(i * 4);
            int term = word * (i % 2 == 0 ? keyA : keyB);
            int offset = rol16(word) * (i % 2 == 0 ? 0xEF0569FB : 0xC31713DB);
            if (i == 0) {
                term += 0xF2F90B1A * factors[0];
                offset += 0x0B1A0000;
            }
            terms[COEFFICIENTS.length + i] = term;
            offsets[COEFFICIENTS.length + i] = offset;
        }
        int swapAcc = 0;
        int swapLast = 0;
        int state = 0;
        int acc = 0;
        int[] constants = {0xCF98B111, 0x87085B9F, 0x12CEB96D, 0x257E1D83};
        for (int i = 0; i < terms.length; i += 2) {
            int x = terms[i];
            int y = terms[i + 1];
            int q = rol16(offsets[i] + x) * 0x76F50F34;
            swapAcc += rol16(q) * 0xC3EFEA97 + q;
            q = rol16(offsets[i + 1] + y) * 0x1881CE3C;
            swapLast = rol16(q) * 0x35BD1EC9 + q;
            swapAcc += swapLast;
            state = state * keyA + x;
            for (int constant : constants) state = rol16(state) * constant;
            acc += state;
            int t = rol16(state * keyB + y) * 0xA27416F5;
            t = rol16(t) * 0xD38396FF;
            state = rol16(rol16(t) * 0x7C932B89) * 0xBFA49F69;
            acc += state;
        }
        return ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(swapLast ^ state).putInt(swapAcc ^ acc).array();
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format("%02X", value & 255));
        return result.toString();
    }
}
