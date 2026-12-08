package com.example.aiquizlite;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.google.android.material.textfield.TextInputEditText;

import org.junit.Test;
import org.junit.After;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

import static org.junit.Assert.*;

/** Run on an isolated test device: exercises real Activity lifecycle and SharedPreferences. */
@RunWith(AndroidJUnit4.class)
public class MockExamFlowTest {
    @After public void closeRemainingResultPage() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED)) activity.finish();
        });
    }

    @Test public void fillAndPartialMatchingSurviveExitThenCompletedHistoryReopens() {
        Context context = ApplicationProvider.getApplicationContext();
        String bankId = QuestionRepository.findQuestionBank(context, null).getId();
        Question fill = new Question("qa-fill", 1, "回归测试", 1, "fill_blank", "输入安全区域",
                Collections.emptyList(), Arrays.asList("Local", "安全区域"), null, "填空解析快照");
        MatchingData matching = new MatchingData(MatchingData.LEFT_REUSABLE,
                Arrays.asList(new MatchingData.Item("L1", "左一"), new MatchingData.Item("L2", "左二")),
                Arrays.asList(new MatchingData.Item("R1", "右一"), new MatchingData.Item("R2", "右二")),
                Arrays.asList(new MatchingData.Pair("L1", "R1"), new MatchingData.Pair("L1", "R2")));
        Question match = new Question("qa-match", 2, "回归测试", 2, "matching", "连接两个项目",
                Collections.emptyList(), Collections.emptyList(), null, "连线解析快照",
                matching, Collections.emptyList());
        MockExamAttempt attempt = MockExamAttempt.create(bankId, Arrays.asList(fill, match),
                new Random(1), System.currentTimeMillis(), 0, false, false);
        new MockExamStore(context).save(attempt);
        Intent examIntent = new Intent(context, QuizActivity.class)
                .putExtra(QuizActivity.EXTRA_MODE, QuizActivity.MODE_MOCK)
                .putExtra(QuizActivity.EXTRA_QUESTION_BANK, bankId);
        try (ActivityScenario<QuizActivity> exam = ActivityScenario.launch(examIntent)) {
            exam.onActivity(activity -> {
                TextInputEditText input = find(activity.findViewById(R.id.optionsContainer), TextInputEditText.class);
                assertNotNull(input);
                input.setText("LOCAL。");
                activity.findViewById(R.id.primaryButton).performClick();
                MatchingQuestionView view = find(activity.findViewById(R.id.optionsContainer), MatchingQuestionView.class);
                assertNotNull(view);
                view.setSelectedPairs(Collections.singletonList(new MatchingData.Pair("L1", "R1")));
            });
            exam.recreate();
            exam.onActivity(activity -> {
                MatchingQuestionView view = find(activity.findViewById(R.id.optionsContainer), MatchingQuestionView.class);
                assertEquals(1, view.getSelectedPairs().size());
            });
            exam.moveToState(Lifecycle.State.CREATED);
        }
        MockExamAttempt saved = new MockExamStore(context).getInProgress(bankId);
        assertNotNull(saved);
        assertEquals(attempt.getId(), saved.getId());
        assertEquals(1, saved.getCurrentIndex());
        assertEquals(Collections.singletonList("LOCAL。"), saved.findItem("qa-fill").getSelectedAnswers());
        assertEquals(1, saved.findItem("qa-match").getSelectedPairs().size());
        assertEquals(1, saved.getUnansweredCount());

        try (ActivityScenario<QuizActivity> exam = ActivityScenario.launch(examIntent)) {
            exam.onActivity(activity -> {
                MatchingQuestionView view = find(activity.findViewById(R.id.optionsContainer), MatchingQuestionView.class);
                assertEquals(1, view.getSelectedPairs().size());
                view.setSelectedPairs(matching.getCorrectPairs());
                activity.findViewById(R.id.primaryButton).performClick();
            });
        }
        MockExamAttempt completed = new MockExamStore(context).load(attempt.getId());
        assertTrue(completed.isCompleted());
        assertEquals(100, completed.getScore());
        assertNull(new MockExamStore(context).getInProgress(bankId));

        Intent resultIntent = new Intent(context, MockResultActivity.class)
                .putExtra(QuizActivity.EXTRA_MOCK_ATTEMPT_ID, attempt.getId());
        try (ActivityScenario<MockResultActivity> result = ActivityScenario.launch(resultIntent)) {
            result.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertTrue(hasText(root, "100"));
                findText(root, "查看答题详情").performClick();
                findText(root, "未作答 0").performClick();
                assertTrue(hasText(root, "当前筛选下没有题目"));
            });
        }
        Intent historyIntent = new Intent(context, MockHistoryActivity.class)
                .putExtra(QuizActivity.EXTRA_QUESTION_BANK, bankId);
        try (ActivityScenario<MockHistoryActivity> history = ActivityScenario.launch(historyIntent)) {
            Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
            Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(
                    MockResultActivity.class.getName(), null, false);
            history.onActivity(activity -> {
                assertTrue(hasText(activity.getWindow().getDecorView(), "模拟考试记录"));
                assertTrue(hasText(activity.findViewById(R.id.historyRecordsContainer), "100 分"));
                clickSavedHistoryRow(activity.findViewById(R.id.historyRecordsContainer));
            });
            Activity reopened = instrumentation.waitForMonitorWithTimeout(monitor, 5000);
            instrumentation.removeMonitor(monitor);
            assertNotNull("点击历史行应打开成绩页", reopened);
            instrumentation.runOnMainSync(() -> {
                assertTrue(hasText(reopened.getWindow().getDecorView(), "100"));
                reopened.finish();
            });
        }
    }

    private static void clickSavedHistoryRow(ViewGroup rows) {
        for (int i = 0; i < rows.getChildCount(); i++) {
            if (hasText(rows.getChildAt(i), "100 分")) {
                rows.getChildAt(i).performClick();
                return;
            }
        }
        fail("未找到保存的考试历史");
    }

    private static TextView findText(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return (TextView) root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findText(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T extends View> T find(View root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                T found = find(group.getChildAt(i), type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean hasText(View root, String text) {
        if (root instanceof TextView && ((TextView) root).getText().toString().contains(text)) return true;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasText(group.getChildAt(i), text)) return true;
            }
        }
        return false;
    }
}
