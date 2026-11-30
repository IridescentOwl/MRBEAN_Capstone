package org.mrbean.client;

/** Private key-value storage for the login session (Android: app-private SharedPreferences). Null removes. */
public interface SessionStore {
    String get(String key);
    void put(String key,String value);
}
