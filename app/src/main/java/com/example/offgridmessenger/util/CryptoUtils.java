package com.example.offgridmessenger.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

/**
 * KeyPair management and Ed25519/ECDSA signature generation and verification.
 * Prevents identity spoofing by signing packets with a private key and verifying
 * signatures using the paired peer's stored public key.
 */
public final class CryptoUtils {
    private static final String TAG = "CryptoUtils";
    private static final String PREF_NAME = "offgrid_crypto_keys";
    private static final String KEY_PRIVATE = "local_private_key";
    private static final String KEY_PUBLIC = "local_public_key";
    private static final String PREF_PEER_KEYS = "offgrid_peer_pubkeys";

    private static KeyPair cachedKeyPair = null;

    private CryptoUtils() {}

    /**
     * Gets or creates the local device's keypair (Ed25519 with ECDSA fallback).
     */
    public static synchronized KeyPair getOrCreateKeyPair(Context context) {
        if (cachedKeyPair != null) return cachedKeyPair;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String privBase64 = prefs.getString(KEY_PRIVATE, null);
        String pubBase64 = prefs.getString(KEY_PUBLIC, null);

        if (privBase64 != null && pubBase64 != null) {
            try {
                KeyPair pair = loadKeyPair(privBase64, pubBase64);
                if (pair != null) {
                    cachedKeyPair = pair;
                    return pair;
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to load saved keypair, generating new: " + e.getMessage());
            }
        }

        KeyPair pair = generateKeyPair();
        if (pair != null) {
            saveKeyPair(context, pair);
            cachedKeyPair = pair;
        }
        return pair;
    }

    public static String getLocalPublicKeyBase64(Context context) {
        KeyPair pair = getOrCreateKeyPair(context);
        if (pair == null) return "";
        return Base64.encodeToString(pair.getPublic().getEncoded(), Base64.NO_WRAP);
    }

    private static KeyPair generateKeyPair() {
        // Try Ed25519 first, fallback to EC (ECDSA P-256)
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519");
            return kpg.generateKeyPair();
        } catch (Exception e) {
            try {
                KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
                kpg.initialize(256);
                return kpg.generateKeyPair();
            } catch (Exception ex) {
                Log.e(TAG, "Failed to generate KeyPair: " + ex.getMessage(), ex);
                return null;
            }
        }
    }

    private static void saveKeyPair(Context context, KeyPair pair) {
        String privBase64 = Base64.encodeToString(pair.getPrivate().getEncoded(), Base64.NO_WRAP);
        String pubBase64 = Base64.encodeToString(pair.getPublic().getEncoded(), Base64.NO_WRAP);
        context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PRIVATE, privBase64)
                .putString(KEY_PUBLIC, pubBase64)
                .apply();
    }

    private static KeyPair loadKeyPair(String privBase64, String pubBase64) {
        byte[] privBytes = Base64.decode(privBase64, Base64.NO_WRAP);
        byte[] pubBytes = Base64.decode(pubBase64, Base64.NO_WRAP);

        String[] algos = new String[]{"Ed25519", "EC"};
        for (String algo : algos) {
            try {
                KeyFactory kf = KeyFactory.getInstance(algo);
                PrivateKey priv = kf.generatePrivate(new PKCS8EncodedKeySpec(privBytes));
                PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(pubBytes));
                return new KeyPair(pub, priv);
            } catch (Exception ignored) {}
        }
        return null;
    }

    public static String signData(Context context, String data) {
        if (data == null) return "";
        KeyPair pair = getOrCreateKeyPair(context);
        if (pair == null) return "";
        try {
            String algo = pair.getPrivate().getAlgorithm();
            String sigAlgo = "Ed25519".equalsIgnoreCase(algo) ? "Ed25519" : "SHA256withECDSA";
            Signature sig = Signature.getInstance(sigAlgo);
            sig.initSign(pair.getPrivate());
            sig.update(data.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(sig.sign(), Base64.NO_WRAP);
        } catch (Exception e) {
            Log.e(TAG, "Error signing data: " + e.getMessage(), e);
            return "";
        }
    }

    public static boolean verifySignature(String data, String signatureBase64, String publicKeyBase64) {
        if (data == null || signatureBase64 == null || signatureBase64.isEmpty()
                || publicKeyBase64 == null || publicKeyBase64.isEmpty()) {
            return false;
        }
        try {
            byte[] pubBytes = Base64.decode(publicKeyBase64, Base64.NO_WRAP);
            byte[] sigBytes = Base64.decode(signatureBase64, Base64.NO_WRAP);

            PublicKey pubKey = null;
            String sigAlgo = "SHA256withECDSA";

            String[] algos = new String[]{"Ed25519", "EC"};
            for (String algo : algos) {
                try {
                    KeyFactory kf = KeyFactory.getInstance(algo);
                    pubKey = kf.generatePublic(new X509EncodedKeySpec(pubBytes));
                    if ("Ed25519".equalsIgnoreCase(algo)) {
                        sigAlgo = "Ed25519";
                    }
                    break;
                } catch (Exception ignored) {}
            }

            if (pubKey == null) return false;

            Signature sig = Signature.getInstance(sigAlgo);
            sig.initVerify(pubKey);
            sig.update(data.getBytes(StandardCharsets.UTF_8));
            return sig.verify(sigBytes);
        } catch (Exception e) {
            Log.w(TAG, "Signature verification exception: " + e.getMessage());
            return false;
        }
    }

    public static void savePeerPublicKey(Context context, String peerId, String pubKeyBase64) {
        if (peerId == null || peerId.isEmpty() || pubKeyBase64 == null || pubKeyBase64.isEmpty()) return;
        context.getApplicationContext().getSharedPreferences(PREF_PEER_KEYS, Context.MODE_PRIVATE)
                .edit().putString(peerId, pubKeyBase64).apply();
    }

    public static String getPeerPublicKey(Context context, String peerId) {
        if (peerId == null || peerId.isEmpty()) return null;
        return context.getApplicationContext().getSharedPreferences(PREF_PEER_KEYS, Context.MODE_PRIVATE)
                .getString(peerId, null);
    }
}
