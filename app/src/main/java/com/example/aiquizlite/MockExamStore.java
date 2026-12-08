package com.example.aiquizlite;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class MockExamStore {
    private static final String PREF_NAME = "mock_exam_attempts";
    private static final String ATTEMPT_PREFIX = "attempt_";
    private static final String ACTIVE_PREFIX = "active_";
    private final SharedPreferences preferences;

    public MockExamStore(Context context) {
        this(context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE));
    }

    MockExamStore(SharedPreferences preferences) {
        this.preferences = preferences;
    }

    public void save(MockExamAttempt attempt) {
        SharedPreferences.Editor editor = preferences.edit()
                .putString(ATTEMPT_PREFIX + attempt.getId(), attempt.toJson());
        String activeKey = ACTIVE_PREFIX + attempt.getQuestionBankId();
        if (!attempt.isCompleted()) {
            editor.putString(activeKey, attempt.getId());
        } else if (attempt.getId().equals(preferences.getString(activeKey, ""))) {
            editor.putString(activeKey, "");
        }
        editor.commit();
    }

    public List<MockExamAttempt> getAttempts(String questionBankId) {
        List<MockExamAttempt> attempts = new ArrayList<>();
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            if (!entry.getKey().startsWith(ATTEMPT_PREFIX) || !(entry.getValue() instanceof String)) continue;
            MockExamAttempt attempt = MockExamAttempt.fromJson((String) entry.getValue());
            if (attempt != null && questionBankId.equals(attempt.getQuestionBankId())
                    && !attempt.getItems().isEmpty()) attempts.add(attempt);
        }
        attempts.sort(Comparator.comparingLong(MockExamAttempt::getCreatedAt).reversed());
        return attempts;
    }

    public MockExamAttempt getInProgress(String questionBankId) {
        String activeKey = ACTIVE_PREFIX + questionBankId;
        if (preferences.contains(activeKey)) {
            MockExamAttempt attempt = load(preferences.getString(activeKey, ""));
            return attempt != null && !attempt.isCompleted() && !attempt.getItems().isEmpty()
                    && questionBankId.equals(attempt.getQuestionBankId()) ? attempt : null;
        }
        // Older versions saved attempts without a resume pointer.
        List<MockExamAttempt> attempts = getAttempts(questionBankId);
        return !attempts.isEmpty() && !attempts.get(0).isCompleted() ? attempts.get(0) : null;
    }

    public MockExamAttempt load(String attemptId) {
        if (attemptId == null || attemptId.trim().isEmpty()) {
            return null;
        }
        return MockExamAttempt.fromJson(preferences.getString(
                ATTEMPT_PREFIX + attemptId,
                ""
        ));
    }
}
