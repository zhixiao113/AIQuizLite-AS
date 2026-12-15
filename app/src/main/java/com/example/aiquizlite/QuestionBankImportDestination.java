package com.example.aiquizlite;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;

/** A destination is only written after the bank itself has been saved successfully. */
final class QuestionBankImportDestination {
    private final String groupId;
    private final String newGroupName;

    QuestionBankImportDestination(String groupId, String newGroupName) {
        this.groupId = groupId;
        this.newGroupName = newGroupName;
    }

    static QuestionBankGroups loadGroups(Context context) {
        return QuestionBankGroups.decode(preferences(context)
                .getString(QuestionBankGroups.PREF_KEY, "{}"));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("question_repository", Context.MODE_PRIVATE);
    }

    private QuestionBankGroups.Group findOrCreate(QuestionBankGroups groups) {
        if (newGroupName != null) return groups.create(newGroupName);
        if (groupId == null) return null;
        for (QuestionBankGroups.Group group : groups.all()) {
            if (group.id.equals(groupId)) return group;
        }
        throw new IllegalArgumentException("目标分组已不存在，请重新选择");
    }

    void validate(Context context) {
        findOrCreate(loadGroups(context));
    }

    void assign(Context context, String bankId) {
        if (groupId == null && newGroupName == null) return;
        QuestionBankGroups groups = loadGroups(context);
        QuestionBankGroups.Group group = findOrCreate(groups);
        groups.move(Collections.singletonList(bankId), group);
        group.expanded = true;
        preferences(context).edit().putString(QuestionBankGroups.PREF_KEY, groups.encode()).apply();
    }
}
