package app.reservasgym;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Cifra las contraseñas con una clave que vive en el almacén seguro del móvil y no se puede sacar. */
final class Secreto {
    private static final String ALIAS = "claves";
    private Secreto() { }

    private static SecretKey clave() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        SecretKey k = (SecretKey) ks.getKey(ALIAS, null); if (k != null) return k;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }
    static String cifra(String s) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, clave());
        byte[] iv = c.getIV(), d = c.doFinal(s.getBytes("UTF-8")), r = new byte[iv.length + d.length + 1];
        r[0] = (byte) iv.length; System.arraycopy(iv, 0, r, 1, iv.length); System.arraycopy(d, 0, r, 1 + iv.length, d.length);
        return Base64.encodeToString(r, Base64.NO_WRAP);
    }
    static String descifra(String s) throws Exception {
        byte[] r = Base64.decode(s, Base64.NO_WRAP); int n = r[0];
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, clave(), new GCMParameterSpec(128, r, 1, n));
        return new String(c.doFinal(r, 1 + n, r.length - 1 - n), "UTF-8");
    }
}
