package com.samhuckaby.music;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

final class ServerStore {
  private static final String ALIAS = "music_server_profiles";
  private final SharedPreferences prefs;
  private final ArrayList<Models.Server> profiles = new ArrayList<>();
  private String activeId, error;

  ServerStore(Context context) {
    prefs = context.getSharedPreferences("music_device", Context.MODE_PRIVATE);
    load();
  }

  List<Models.Server> all() {
    return List.copyOf(profiles);
  }

  Models.Server active() {
    for (Models.Server s : profiles) if (s.id.equals(activeId)) return s;
    return profiles.isEmpty() ? null : profiles.get(0);
  }

  Models.Server find(String id) {
    for (Models.Server s : profiles) if (s.id.equals(id)) return s;
    return null;
  }

  boolean reducedArtwork() {
    return prefs.getBoolean("reduced_artwork", true);
  }

  String consumeError() {
    String value = error;
    error = null;
    return value;
  }

  void setReducedArtwork(boolean value) {
    prefs.edit().putBoolean("reduced_artwork", value).apply();
  }

  void save(Models.Server server) {
    for (int i = 0; i < profiles.size(); i++)
      if (profiles.get(i).id.equals(server.id)) {
        profiles.set(i, server);
        persist();
        return;
      }
    profiles.add(server);
    if (activeId == null) activeId = server.id;
    persist();
  }

  void select(String id) {
    activeId = id;
    persist();
  }

  void remove(String id) {
    if (profiles.size() <= 1) return;
    profiles.removeIf(x -> x.id.equals(id));
    if (id.equals(activeId)) activeId = profiles.get(0).id;
    persist();
  }

  private void load() {
    try {
      String value = prefs.getString("servers", null);
      if (value == null) return;
      JSONObject root = new JSONObject(decrypt(value));
      activeId = root.optString("activeId", null);
      JSONArray a = root.optJSONArray("profiles");
      if (a != null)
        for (int i = 0; i < a.length(); i++) profiles.add(Models.Server.from(a.getJSONObject(i)));
    } catch (Exception ignored) {
      profiles.clear();
      activeId = null;
      error = "Saved server profiles could not be decrypted. Add the server again.";
    }
  }

  private void persist() {
    try {
      JSONObject root = new JSONObject();
      root.put("activeId", activeId);
      JSONArray a = new JSONArray();
      for (Models.Server s : profiles) a.put(s.json());
      root.put("profiles", a);
      prefs.edit().putString("servers", encrypt(root.toString())).apply();
    } catch (Exception e) {
      error = "Could not securely save server profiles. Check the device lock and try again.";
    }
  }

  private SecretKey key() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(ALIAS))
      return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
    KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    gen.init(
        new KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build());
    return gen.generateKey();
  }

  private String encrypt(String text) throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key());
    byte[] encrypted = c.doFinal(text.getBytes(StandardCharsets.UTF_8));
    return Base64.encodeToString(c.getIV(), Base64.NO_WRAP)
        + ":"
        + Base64.encodeToString(encrypted, Base64.NO_WRAP);
  }

  private String decrypt(String value) throws Exception {
    String[] parts = value.split(":", 2);
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(
        Cipher.DECRYPT_MODE,
        key(),
        new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
    return new String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
  }
}
