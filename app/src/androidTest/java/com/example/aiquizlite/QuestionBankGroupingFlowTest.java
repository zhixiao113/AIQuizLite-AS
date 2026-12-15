package com.example.aiquizlite;

import android.content.Context;
import android.content.Intent;
import android.widget.EditText;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.Assert.*;

/** Uses synthetic data only; run on an isolated Android test installation. */
@RunWith(AndroidJUnit4.class)
public class QuestionBankGroupingFlowTest {
    @Test public void groupingSearchMoveBackupAndDissolveKeepTheSameBankAndAttempt() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String first = seed(context, "QA Volume 01");
        String second = seed(context, "QA Volume 02");
        String third = seed(context, "QA Volume 03");
        MockExamStore attempts = new MockExamStore(context);
        MockExamAttempt original = MockExamAttempt.create(second,
                QuestionRepository.load(context, second), new Random(1), System.currentTimeMillis(),
                0, false, false);
        attempts.save(original);
        Intent intent = new Intent(context, QuestionBankActivity.class)
                .putExtra(QuizActivity.EXTRA_QUESTION_BANK, second);

        try (ActivityScenario<QuestionBankActivity> scenario = ActivityScenario.launch(intent)) {
            onView(withText("管理")).perform(click());
            onData(equalTo("QA Volume 01")).perform(click());
            onData(equalTo("QA Volume 02")).perform(click());
            onData(equalTo("QA Volume 03")).perform(click());
            onView(withText("下一步")).perform(click());
            newGroup("QA Datacom");
            onView(withText(startsWith("QA Volume 02"))).check(doesNotExist());

            onView(withHint("搜索题库名称")).perform(replaceText("volume 02"), closeSoftKeyboard());
            onView(withText(startsWith("QA Volume 02"))).check(matches(isDisplayed()));
            onView(withText(startsWith("分组：QA Datacom"))).check(matches(isDisplayed()));
            onView(withHint("搜索题库名称")).perform(replaceText(""), closeSoftKeyboard());
            onView(withContentDescription(startsWith("展开 QA Datacom"))).perform(click());
            scenario.recreate();
            onView(withContentDescription(startsWith("折叠 QA Datacom"))).check(matches(isDisplayed()));

            onView(withText("管理")).perform(click());
            onData(equalTo("QA Volume 02 · QA Datacom")).perform(click());
            onView(withText("下一步")).perform(click());
            newGroup("QA Other");
        }

        assertEquals(original.getId(), attempts.getInProgress(second).getId());
        FullBackupManager.CreatedBackup backup = FullBackupManager.create(context);
        FullBackupManager.PreparedBackup prepared = FullBackupManager.prepare(context,
                new FileInputStream(backup.getFile()));
        try {
            FullBackupManager.clearAllNonSensitiveData(context);
            assertNull(attempts.getInProgress(second));
            assertFalse(context.getSharedPreferences("question_repository", Context.MODE_PRIVATE)
                    .contains(QuestionBankGroups.PREF_KEY));
            FullBackupManager.restore(context, prepared);
            assertEquals(original.getId(), attempts.getInProgress(second).getId());
            try (ActivityScenario<QuestionBankActivity> scenario = ActivityScenario.launch(intent)) {
                onView(withContentDescription(startsWith("展开 QA Other"))).check(matches(isDisplayed()));
                onView(withContentDescription("管理分组：QA Other")).perform(click());
                onData(equalTo("解散分组")).perform(click());
                onView(withText("解散")).perform(click());
                onView(withContentDescription(startsWith("展开 QA Other"))).check(doesNotExist());
                onView(withHint("搜索题库名称")).perform(replaceText("volume 02"), closeSoftKeyboard());
                onView(withText(startsWith("分组：未分组"))).check(matches(isDisplayed()));
            }
            for (String id : Arrays.asList(first, second, third)) {
                assertEquals(id, QuestionRepository.findQuestionBank(context, id).getId());
                assertEquals(1, QuestionRepository.load(context, id).size());
            }
            assertEquals(original.getId(), attempts.getInProgress(second).getId());
        } finally {
            backup.getFile().delete();
            prepared.getFile().delete();
        }
    }

    private static void newGroup(String name) {
        onData(equalTo("＋ 新建分组")).perform(click());
        onView(isAssignableFrom(EditText.class)).perform(replaceText(name), closeSoftKeyboard());
        onView(withText("保存")).perform(click());
    }

    private static String seed(Context context, String name) throws Exception {
        // Avoid a collision with the repository's millisecond import ID.
        Thread.sleep(5);
        JSONObject question = new JSONObject().put("id", "fixture").put("index", 1)
                .put("paper", "QA").put("numberInPaper", 1).put("type", "fill_blank")
                .put("stem", "输入 _____").put("options", new JSONArray())
                .put("answers", new JSONArray(Collections.singletonList("答案")));
        return QuestionRepository.importQuestionBank(context, name, new JSONArray().put(question)).getId();
    }
}
