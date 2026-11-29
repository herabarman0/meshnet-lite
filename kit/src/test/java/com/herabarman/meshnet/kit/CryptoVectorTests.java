package com.herabarman.meshnet.kit;

import static com.herabarman.meshnet.kit.KitTests.check;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Checks the cryptography against OFFICIAL published test vectors (RFC 5869, RFC 4231, FIPS 180, NIST GCM, RFC 6979 curve points),
 * not against itself. It covers the engine's own code (HKDF, the hand-written P-256 arithmetic, point compression) and confirms that the
 * platform's providers behave on this machine. It is not an audit: other primitives and the protocol design still need an independent review.
 */
public final class CryptoVectorTests {
    static byte[] hex(String s) {
        s = s.replace(" ", "");
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }
    static String hx(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
    static byte[] fill(int n, int v) { byte[] b = new byte[n]; java.util.Arrays.fill(b, (byte) v); return b; }
    static byte[] der(BigInteger r, BigInteger s) {
        byte[] a = r.toByteArray(), b = s.toByteArray();
        byte[] o = new byte[6 + a.length + b.length];
        o[0] = 0x30; o[1] = (byte) (4 + a.length + b.length);
        o[2] = 0x02; o[3] = (byte) a.length; System.arraycopy(a, 0, o, 4, a.length);
        o[4 + a.length] = 0x02; o[5 + a.length] = (byte) b.length; System.arraycopy(b, 0, o, 6 + a.length, b.length);
        return o;
    }

    public static void main(String[] args) throws Exception {
        // RFC 5869 HKDF-SHA256, test cases 1, 2 and 3
        check("HKDF RFC 5869 case 1", hx(Ratchet.hkdf(hex("000102030405060708090a0b0c"), fill(22, 0x0b), hex("f0f1f2f3f4f5f6f7f8f9"), 42))
                .equals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"));
        byte[] ikm2 = new byte[80], salt2 = new byte[80], info2 = new byte[80];
        for (int i = 0; i < 80; i++) { ikm2[i] = (byte) i; salt2[i] = (byte) (0x60 + i); info2[i] = (byte) (0xb0 + i); }
        check("HKDF RFC 5869 case 2 (long inputs, 82 bytes out)", hx(Ratchet.hkdf(salt2, ikm2, info2, 82))
                .equals("b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c59045a99cac7827271cb41c65e590e09da3275600c2f09b8367793a9aca3db71cc30c58179ec3e87c14c01d5c1f3434f1d87"));
        check("HKDF RFC 5869 case 3 (empty salt and info)", hx(Ratchet.hkdf(new byte[0], fill(22, 0x0b), new byte[0], 42))
                .equals("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8"));

        // RFC 4231 HMAC-SHA256 case 2, FIPS 180 SHA-256
        javax.crypto.Mac m = javax.crypto.Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec("Jefe".getBytes(StandardCharsets.US_ASCII), "HmacSHA256"));
        check("HMAC-SHA256 RFC 4231 case 2", hx(m.doFinal("what do ya want for nothing?".getBytes(StandardCharsets.US_ASCII)))
                .equals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"));
        check("SHA-256 of \"abc\"", hx(MessageDigest.getInstance("SHA-256").digest("abc".getBytes(StandardCharsets.US_ASCII)))
                .equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
        check("LostCrypto.sha256 joins parts like one message", hx(LostCrypto.sha256("a".getBytes(), "bc".getBytes()))
                .equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));

        // NIST AES-128-GCM test case 2 (zero key, zero IV, 16 zero bytes)
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(new byte[16], "AES"), new GCMParameterSpec(128, new byte[12]));
        check("AES-GCM NIST test case 2", hx(c.doFinal(new byte[16])).equals("0388dace60b6a392f328c2b971b2fe78ab6e47d42cec13bdf53a67b21257bddf"));

        // P-256 arithmetic: 1G, 2G (published), RFC 6979 A.2.5 key pair, and n*G = infinity
        byte[] g2 = LostCrypto.encode(LostCrypto.multiplyG(BigInteger.valueOf(2)));
        check("P-256: 2G matches the published point", hx(g2).equals("047cf27b188d034f7e8a52380304b51ac3c08969e277f21b35a60b48fc47669978" + "07775510db8ed040293d9ac69f7430dbba7dade63ce982299e04b79d227873d1"));
        BigInteger d = new BigInteger("c9afa9d845ba75166b5c215767b1d6934e50c3db36e89b127b8a622b120f6721", 16);
        byte[] pub = LostCrypto.encode(LostCrypto.multiplyG(d));
        check("P-256: RFC 6979 A.2.5 public key from private key", hx(pub).equals("04" + "60fed4ba255a9d31c961eb74c6356d68c049b8923b61fa6ce669622e60f29fb6" + "7903fe1008b8bc99a41ae9e95628bc64f2f1b20c2d7e9f5177a3c294d4462299"));
        BigInteger n = new BigInteger("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551", 16);
        check("P-256: (n-1)*G is the negation of G (same x)", LostCrypto.multiplyG(n.subtract(BigInteger.ONE)).getAffineX().equals(LostCrypto.multiplyG(BigInteger.ONE).getAffineX()));
        check("P-256: n*G is the point at infinity", LostCrypto.multiplyG(n) == null);

        // compression round trip, and rejection of x values that are not on the curve
        byte[] comp = IdentityKeys.compress(pub);
        check("P-256: compress then decompress gives the same point", java.util.Arrays.equals(IdentityKeys.decompress(comp), pub));
        byte[] odd = comp.clone(); odd[0] ^= 1;
        byte[] flipped = IdentityKeys.decompress(odd);
        check("P-256: other sign gives the other y (P - y)", flipped != null && !java.util.Arrays.equals(flipped, pub) && java.util.Arrays.equals(java.util.Arrays.copyOfRange(flipped, 1, 33), java.util.Arrays.copyOfRange(pub, 1, 33)));
        int bad = 0, tried = 0;
        for (int x = 1; x < 300; x++) {
            byte[] cc = new byte[33]; cc[0] = 2; cc[32] = (byte) x; cc[31] = (byte) (x >> 8);
            byte[] r = IdentityKeys.decompress(cc);
            tried++;
            if (r == null) bad++; else { // when it decodes, the point must really lie on the curve
                BigInteger px = new BigInteger(1, java.util.Arrays.copyOfRange(r, 1, 33)), py = new BigInteger(1, java.util.Arrays.copyOfRange(r, 33, 65));
                BigInteger p = new BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16);
                BigInteger b = new BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16);
                if (!py.multiply(py).mod(p).equals(px.pow(3).subtract(px.multiply(BigInteger.valueOf(3))).add(b).mod(p))) bad += 1000;
            }
        }
        check("P-256: decompress never returns a point off the curve (" + tried + " x values)", bad < 1000);
        check("P-256: decompress rejects bad prefix and length", IdentityKeys.decompress(new byte[33]) == null && IdentityKeys.decompress(new byte[32]) == null);

        // ECDSA verification against RFC 6979 A.2.5 (P-256, SHA-256, message "sample")
        BigInteger r = new BigInteger("efd48b2aacb6a8fd1140dd9cd45e81d69d2c877b56aaf991c34d0ea84eaf3716", 16);
        BigInteger s = new BigInteger("f7cb1c942d657c41d436c7a1b6e29f65f3e900dbb9aff4064dc4ab2f843acda8", 16);
        byte[] msg = "sample".getBytes(StandardCharsets.US_ASCII);
        check("ECDSA: RFC 6979 signature verifies", IdentityKeys.verify(pub, msg, der(r, s)));
        check("ECDSA: other message is refused", !IdentityKeys.verify(pub, "Sample".getBytes(StandardCharsets.US_ASCII), der(r, s)));
        check("ECDSA: altered signature is refused", !IdentityKeys.verify(pub, msg, der(r, s.add(BigInteger.ONE))));
        byte[] pub2 = pub.clone(); pub2[40] ^= 1;
        check("ECDSA: a public key that is not on the curve is refused, no exception", !IdentityKeys.verify(pub2, msg, der(r, s)));
        check("ECDSA: garbage signature is refused, no exception", !IdentityKeys.verify(pub, msg, new byte[]{1, 2, 3}));
        check("ECDSA: empty inputs are refused, no exception", !IdentityKeys.verify(new byte[0], new byte[0], new byte[0]));

        KitTests.finish();
    }
}
