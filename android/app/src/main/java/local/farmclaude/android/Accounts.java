package local.farmclaude.android;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Senarai akaun. Setiap id ialah nama profil WebView, jadi id tak boleh berubah. */
final class Accounts {
    static final class Account {
        final String id;
        String name;

        Account(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private final SharedPreferences prefs;
    final List<Account> list = new ArrayList<>();

    Accounts(Context context) {
        prefs = context.getSharedPreferences("akaun", Context.MODE_PRIVATE);
        try {
            JSONArray array = new JSONArray(prefs.getString("senarai", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                list.add(new Account(o.getString("id"), o.getString("nama")));
            }
        } catch (JSONException e) {
            throw new IllegalStateException("Senarai akaun rosak", e);
        }
    }

    Account add(String name) {
        Account account = new Account("akaun-" + UUID.randomUUID(), name);
        list.add(account);
        save();
        return account;
    }

    void rename(Account account, String name) {
        account.name = name;
        save();
    }

    void remove(Account account) {
        list.remove(account);
        Set<String> waiting = pendingDeletes();
        waiting.add(account.id);
        prefs.edit().putStringSet("buang", waiting).apply();
        save();
    }

    Account find(String id) {
        for (Account account : list) if (account.id.equals(id)) return account;
        return null;
    }

    Set<String> pendingDeletes() {
        return new HashSet<>(prefs.getStringSet("buang", new HashSet<>()));
    }

    void setPendingDeletes(Set<String> ids) {
        prefs.edit().putStringSet("buang", ids).apply();
    }

    String last() {
        return prefs.getString("akhir", null);
    }

    void setLast(String id) {
        prefs.edit().putString("akhir", id).apply();
    }

    private void save() {
        JSONArray array = new JSONArray();
        try {
            for (Account a : list) array.put(new JSONObject().put("id", a.id).put("nama", a.name));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs.edit().putString("senarai", array.toString()).commit();
    }
}
