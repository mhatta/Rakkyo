package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import android.content.SharedPreferences;

import org.junit.Before;
import org.junit.Test;

/** Turning the password off and on again must not lose the profiles (#14). */
public class PrefsTest {
    private FakePreferences stored;
    private Prefs prefs;

    @Before
    public void setUp() {
        stored = new FakePreferences();
        prefs = Prefs.of(stored);
    }

    @Test
    public void testOffAndOnKeepsProfilesAndPasswords() {
        prefs.addProfile("Default");
        prefs.addProfile("Firefox");
        final Map<String, String> before = prefs.snapshot().passwords;
        assertEquals(2, before.size());

        prefs.setPasswordRequired(false, null);
        // Also after the app is started again.
        prefs = Prefs.of(stored);
        assertFalse(prefs.isPasswordRequired());
        assertEquals(2, prefs.getProfiles().size());

        prefs.setPasswordRequired(true, "Default");
        assertTrue(prefs.isPasswordRequired());
        assertEquals(before, prefs.snapshot().passwords);
    }

    /** What Orchid is given while it is off: no password, or it would go on requiring one. */
    @Test
    public void testOffTakesNoPassword() {
        prefs.addProfile("Firefox");
        assertTrue(prefs.snapshot().isPasswordRequired());
        prefs.setPasswordRequired(false, null);
        assertTrue(prefs.snapshot().passwords.isEmpty());
        assertFalse(prefs.snapshot().isPasswordRequired());
    }

    @Test
    public void testDeletingTheLastProfileTurnsItOff() {
        prefs.addProfile("Firefox");
        prefs.removeProfile("Firefox");
        assertFalse(prefs.isPasswordRequired());
        // It stays deleted.
        prefs.setPasswordRequired(true, "Default");
        assertEquals(Collections.singleton("Default"), prefs.snapshot().passwords.keySet());
    }

    /** Settings of 1.1 to 1.6.0 have no "password_required". */
    @Test
    public void testSettingsOfEarlierVersions() {
        stored.values.put("profiles", "");
        assertFalse(prefs.isPasswordRequired());
        stored.values.put("profiles", "Firefox\t" + Passwords.generate());
        assertTrue(prefs.isPasswordRequired());
        assertEquals(1, prefs.snapshot().passwords.size());
    }

    private static final class FakePreferences implements SharedPreferences {
        final Map<String, Object> values = new HashMap<String, Object>();

        @SuppressWarnings("unchecked")
        private <T> T get(String key, T otherwise) {
            return values.containsKey(key) ? (T) values.get(key) : otherwise;
        }

        @Override public Map<String, ?> getAll() { return values; }
        @Override public String getString(String key, String d) { return get(key, d); }
        @Override public Set<String> getStringSet(String key, Set<String> d) { return get(key, d); }
        @Override public int getInt(String key, int d) { return get(key, d); }
        @Override public long getLong(String key, long d) { return get(key, d); }
        @Override public float getFloat(String key, float d) { return get(key, d); }
        @Override public boolean getBoolean(String key, boolean d) { return get(key, d); }
        @Override public boolean contains(String key) { return values.containsKey(key); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }

        @Override
        public Editor edit() {
            return new Editor() {
                private Editor put(String key, Object value) {
                    values.put(key, value);
                    return this;
                }

                @Override public Editor putString(String key, String v) { return put(key, v); }
                @Override public Editor putStringSet(String key, Set<String> v) { return put(key, v); }
                @Override public Editor putInt(String key, int v) { return put(key, v); }
                @Override public Editor putLong(String key, long v) { return put(key, v); }
                @Override public Editor putFloat(String key, float v) { return put(key, v); }
                @Override public Editor putBoolean(String key, boolean v) { return put(key, v); }
                @Override public Editor remove(String key) { values.remove(key); return this; }
                @Override public Editor clear() { values.clear(); return this; }
                @Override public boolean commit() { return true; }
                @Override public void apply() { }
            };
        }
    }
}
