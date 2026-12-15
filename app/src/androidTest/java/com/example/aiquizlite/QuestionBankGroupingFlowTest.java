package com.example.aiquizlite;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.widget.ScrollView;
import android.content.Intent;
import android.widget.EditText;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.swipeLeft;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.allOf;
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
            onView(withText("当前题库")).check(matches(isDisplayed()));
            onView(withText("导入题库")).perform(click());
            onData(equalTo("选择 JSON / ZIP")).check(matches(isDisplayed()));
            onData(equalTo("从下载库导入")).check(matches(isDisplayed()));
            androidx.test.espresso.Espresso.pressBack();

            onView(withText("管理")).perform(click());
            onView(withText("管理题库")).check(matches(isDisplayed()));
            onView(withText("已选 0 个题库")).check(matches(isDisplayed()));
            search("QA Volume 01");
            onView(withContentDescription("选择 QA Volume 01")).perform(scrollTo(), click());
            search("QA Volume 02");
            onView(withContentDescription("选择 QA Volume 02")).perform(scrollTo(), click());
            search("QA Volume 03");
            onView(withContentDescription("选择 QA Volume 03")).perform(scrollTo(), click());
            scenario.recreate();
            onView(withText("已选 3 个题库")).check(matches(isDisplayed()));
            onView(withText("新建分组")).perform(click());
            nameGroup("QA Datacom");
            onView(withText("已选 0 个题库")).check(matches(isDisplayed()));
            onView(withText("完成")).perform(click());
            onView(withContentDescription(startsWith("展开 QA Datacom"))).check(matches(isDisplayed()));
            onView(allOf(withText("QA Volume 02"), isDescendantOfA(isAssignableFrom(ScrollView.class))))
                    .check(doesNotExist());
            capture(context, "01-collapsed.png");

            search("volume 02");
            onView(allOf(withText("QA Volume 02"), isDescendantOfA(isAssignableFrom(ScrollView.class))))
                    .check(matches(isDisplayed()));
            onView(withText(startsWith("1 题 · 分组：QA Datacom"))).check(matches(isDisplayed()));
            search("");
            onView(withContentDescription(startsWith("展开 QA Datacom"))).perform(click());
            scenario.recreate();
            onView(withContentDescription(startsWith("折叠 QA Datacom"))).check(matches(isDisplayed()));
            capture(context, "02-expanded.png");
            onView(withText("QA Volume 01")).perform(scrollTo(), swipeLeft());
            for (String action : Arrays.asList("编辑", "导出", "删除")) {
                onView(allOf(withText(action), isDisplayed())).check(matches(isDisplayed()));
            }
            onView(allOf(withText("QA Volume 02"), isDescendantOfA(isAssignableFrom(ScrollView.class))))
                    .perform(scrollTo(), click());
            onView(withText("当前题库")).check(matches(isDisplayed()));

            Instrumentation instrument = InstrumentationRegistry.getInstrumentation();
            Instrumentation.ActivityMonitor monitor = instrument.addMonitor(QuizActivity.class.getName(), null, false);
            onView(withText("开始练习")).perform(click());
            Activity practice = instrument.waitForMonitorWithTimeout(monitor, 12000);
            instrument.removeMonitor(monitor);
            assertNotNull("当前题库入口应打开日常练习", practice);
            assertEquals(second, practice.getIntent().getStringExtra(QuizActivity.EXTRA_QUESTION_BANK));
            assertEquals(QuizActivity.MODE_DAILY, practice.getIntent().getStringExtra(QuizActivity.EXTRA_MODE));
            instrument.runOnMainSync(practice::finish);

            onView(withText("管理")).perform(click());
            onView(withContentDescription("选择 QA Volume 01")).perform(scrollTo(), click());
            onView(withContentDescription("选择 QA Volume 03")).perform(scrollTo(), click());
            onView(withText("已选 2 个题库")).check(matches(isDisplayed()));
            capture(context, "03-managed.png");
            onView(withText("新建分组")).perform(click());
            nameGroup("QA Other");
            search("QA Volume 02");
            onView(withContentDescription("选择 QA Volume 02")).perform(scrollTo(), click());
            onView(withText("移动到分组")).perform(click());
            onData(equalTo("QA Other")).perform(click());
            onView(withText("完成")).perform(click());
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
                search("volume 02");
                onView(withText(startsWith("1 题 · 分组：未分组"))).check(matches(isDisplayed()));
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

    private static void search(String query) {
        onView(withHint("搜索题库")).perform(replaceText(query), closeSoftKeyboard());
    }

    private static void nameGroup(String name) {
        onView(isAssignableFrom(EditText.class)).inRoot(isDialog()).perform(replaceText(name), closeSoftKeyboard());
        onView(withText("保存")).inRoot(isDialog()).perform(click());
    }

    private static void capture(Context context, String name) {
        File dir = context.getExternalFilesDir("question-bank-ui-qa");
        if (dir == null) return;
        Instrumentation instrument = InstrumentationRegistry.getInstrumentation();
        instrument.waitForIdleSync();
        Bitmap screenshot = instrument.getUiAutomation().takeScreenshot();
        if (screenshot == null) return;
        try (FileOutputStream output = new FileOutputStream(new File(dir, name))) {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, output);
        } catch (IOException ignored) {
            // Screenshot is diagnostic evidence, not part of the functional assertion.
        } finally {
            screenshot.recycle();
        }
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
