package com.example.aiquizlite;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Local presentation metadata. Never writes a question bank or its learning history. */
final class QuestionBankGroups {
    static final String PREF_KEY = "bank_groups_v1";

    static final class Group {
        final String id;
        String name;
        boolean expanded;

        Group(String id, String name, boolean expanded) {
            this.id = id;
            this.name = name;
            this.expanded = expanded;
        }
    }

    private final Map<String, Group> groups = new LinkedHashMap<>();
    private final Map<String, String> memberships = new LinkedHashMap<>();

    List<Group> all() {
        return Collections.unmodifiableList(new ArrayList<>(groups.values()));
    }

    Group groupOf(String bankId) {
        return groups.get(memberships.get(bankId));
    }

    Group create(String name) {
        Group group = new Group(UUID.randomUUID().toString(), checkedName(name, null), false);
        groups.put(group.id, group);
        return group;
    }

    void rename(Group group, String name) {
        group.name = checkedName(name, group.id);
    }

    private String checkedName(String name, String except) {
        String value = name.trim();
        if (value.isEmpty() || value.length() > 40) {
            throw new IllegalArgumentException("分组名称须为 1–40 个字符");
        }
        for (Group other : groups.values()) {
            if (!other.id.equals(except) && other.name.equalsIgnoreCase(value)) {
                throw new IllegalArgumentException("已存在同名分组");
            }
        }
        return value;
    }

    void move(Collection<String> bankIds, Group target) {
        if (target != null && !groups.containsKey(target.id)) {
            throw new IllegalArgumentException("目标分组不存在");
        }
        for (String id : bankIds) {
            if (target == null) memberships.remove(id);
            else memberships.put(id, target.id);
        }
    }

    void dissolve(Group group) {
        groups.remove(group.id);
        for (Iterator<String> values = memberships.values().iterator(); values.hasNext();) {
            if (group.id.equals(values.next())) values.remove();
        }
    }

    boolean retainBanks(Collection<String> currentBankIds) {
        return memberships.keySet().retainAll(currentBankIds);
    }

    static boolean matches(String bankName, String query) {
        return bankName.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT));
    }

    /** Move within a visible section, preserving the slots of members of other sections. */
    static <T> void reorderWithin(List<T> all, List<T> section, int from, int to) {
        List<T> reordered = new ArrayList<>(section);
        reordered.add(to, reordered.remove(from));
        int next = 0;
        for (int i = 0; i < all.size(); i++) {
            if (section.contains(all.get(i))) all.set(i, reordered.get(next++));
        }
    }

    String encode() {
        try {
            JSONArray serializedGroups = new JSONArray();
            for (Group group : groups.values()) {
                serializedGroups.put(new JSONObject().put("id", group.id)
                        .put("name", group.name).put("expanded", group.expanded));
            }
            return new JSONObject().put("groups", serializedGroups)
                    .put("memberships", new JSONObject(memberships)).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static QuestionBankGroups decode(String raw) {
        QuestionBankGroups state = new QuestionBankGroups();
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray array = root.optJSONArray("groups");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.optJSONObject(i);
                    if (item == null) continue;
                    String id = item.optString("id", "");
                    String name = item.optString("name", "").trim();
                    if (!id.isEmpty() && !name.isEmpty()) {
                        state.groups.put(id, new Group(id, name, item.optBoolean("expanded")));
                    }
                }
            }
            JSONObject members = root.optJSONObject("memberships");
            if (members != null) {
                for (Iterator<String> keys = members.keys(); keys.hasNext();) {
                    String id = keys.next();
                    String groupId = members.optString(id, "");
                    if (state.groups.containsKey(groupId)) state.memberships.put(id, groupId);
                }
            }
        } catch (JSONException ignored) {
            // A missing or unreadable presentation preference must not hide any bank.
        }
        return state;
    }
}
