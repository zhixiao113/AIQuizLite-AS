package com.example.aiquizlite;

import android.content.SharedPreferences;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.Assert.*;

public class MockExamStoreTest {
    private final Map<String, Object> persisted = new HashMap<>();

    private MockExamStore store() {
        Map<String, Object> pending = new HashMap<>();
        SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "putString": pending.put((String) args[0], args[1]); return proxy;
                        case "commit": persisted.putAll(pending); pending.clear(); return true;
                        default: throw new AssertionError(method.getName());
                    }
                });
        SharedPreferences preferences = (SharedPreferences) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "edit": return editor;
                        case "getString": return persisted.getOrDefault(args[0], args[1]);
                        case "contains": return persisted.containsKey(args[0]);
                        case "getAll": return new HashMap<>(persisted);
                        default: throw new AssertionError(method.getName());
                    }
                });
        return new MockExamStore(preferences);
    }

    private MockExamAttempt attempt(String bank, long time) {
        Question question = new Question("fill", 1, "测试", 1, "fill_blank", "填空",
                Collections.emptyList(), Arrays.asList("Local", "安全区域"), null, null);
        return MockExamAttempt.create(bank, Collections.singletonList(question), new Random(1), time);
    }

    @Test public void recreatedStoreResumesLatestEditedAttemptAndKeepsCompletedHistory() {
        MockExamAttempt first = attempt("bank", 100L);
        first.setSelection("fill", Collections.singletonList("local。"));
        store().save(first);
        MockExamAttempt restored = store().getInProgress("bank");
        assertEquals(first.getId(), restored.getId());
        assertEquals(Collections.singletonList("local。"), restored.findItem("fill").getSelectedAnswers());
        assertEquals(100, restored.getScore());
        MockExamAttempt newer = attempt("bank", 200L);
        store().save(newer);
        assertEquals(newer.getId(), store().getInProgress("bank").getId());
        store().save(restored);
        assertEquals(first.getId(), store().getInProgress("bank").getId());
        restored.markCompleted(300L);
        store().save(restored);
        assertNull(store().getInProgress("bank"));
        List<MockExamAttempt> history = store().getAttempts("bank");
        assertEquals(2, history.size());
        assertEquals(newer.getId(), history.get(0).getId());
        assertTrue(history.get(1).isCompleted());
        assertEquals(100, history.get(1).getScore());
        assertTrue(store().getAttempts("other").isEmpty());
    }

    @Test public void reviewingOlderResultDoesNotReplaceCurrentResumePointer() {
        MockExamAttempt old = attempt("bank", 100L);
        store().save(old);
        old.markCompleted(150L);
        store().save(old);
        MockExamAttempt active = attempt("bank", 200L);
        store().save(active);
        old.markCorrected("fill");
        store().save(old);
        assertEquals(active.getId(), store().getInProgress("bank").getId());
    }

    @Test public void legacyRecordsCanResumeButCorruptAndOtherBankRecordsAreIgnored() {
        MockExamAttempt legacy = attempt("bank", 100L);
        persisted.put("attempt_" + legacy.getId(), legacy.toJson());
        persisted.put("attempt_corrupt", "broken");
        persisted.put("attempt_wrong_type", 1);
        MockExamAttempt other = attempt("other", 999L);
        persisted.put("attempt_" + other.getId(), other.toJson());
        assertEquals(legacy.getId(), store().getInProgress("bank").getId());
        assertEquals(1, store().getAttempts("bank").size());
        legacy.markCompleted(200L);
        persisted.put("attempt_" + legacy.getId(), legacy.toJson());
        assertNull(store().getInProgress("bank"));
    }
}
