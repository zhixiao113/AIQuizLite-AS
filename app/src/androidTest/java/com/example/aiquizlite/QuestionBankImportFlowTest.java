package com.example.aiquizlite;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.system.Os;

import androidx.core.content.FileProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.Assert.*;

/** Synthetic banks and app-provider URIs; does not require a WeChat account. */
@RunWith(AndroidJUnit4.class)
public class QuestionBankImportFlowTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private final String name = "Import QA " + UUID.randomUUID().toString().substring(0, 8);
    private SharedPreferences preferences;
    private String oldGroups;
    private File file;
    private DownloadArchiveStore.ArchiveRecord archive;

    @Before public void setUp() {
        preferences = context.getSharedPreferences("question_repository", Context.MODE_PRIVATE);
        oldGroups = preferences.getString(QuestionBankGroups.PREF_KEY, "{}");
        File directory = new File(context.getCacheDir(), "question_bank_exports");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        file = new File(directory, name + ".zip");
    }

    @After public void cleanUp() throws Exception {
        QuestionRepository.QuestionBank imported = findBank();
        if (imported != null) QuestionRepository.deleteQuestionBank(context, imported.getId());
        preferences.edit().putString(QuestionBankGroups.PREF_KEY, oldGroups).commit();
        if (archive != null) DownloadArchiveStore.delete(context, archive);
        if (file.exists()) assertTrue(file.delete());
    }

    @Test public void externalZipShowsLoadingThenSavesToExistingGroupWithImage() throws Exception {
        String groupName = name + " group";
        QuestionBankGroups groups = QuestionBankImportDestination.loadGroups(context);
        groups.create(groupName);
        preferences.edit().putString(QuestionBankGroups.PREF_KEY, groups.encode()).commit();

        File zip = File.createTempFile("bank-source-", ".zip", context.getCacheDir());
        writeZip(zip, true);
        Os.mkfifo(file.getAbsolutePath(), 0600);
        try {
            startExternal(new Intent(Intent.ACTION_VIEW).setDataAndType(uri(), "application/octet-stream"));
            awaitDisplay("正在读取题库…", false);
            onView(androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom(
                    com.google.android.material.progressindicator.CircularProgressIndicator.class))
                    .check(matches(isDisplayed()));
            assertNull(findBank());
            AtomicReference<Exception> writeError = new AtomicReference<>();
            Thread writer = new Thread(() -> {
                try (InputStream input = new java.io.FileInputStream(zip);
                     FileOutputStream output = new FileOutputStream(file)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                } catch (Exception error) {
                    writeError.set(error);
                }
            });
            writer.setDaemon(true);
            writer.start();
            awaitDisplay("选择导入分组", true);
            writer.join(2000);
            assertFalse(writer.isAlive());
            assertNull(writeError.get());
            onData(equalTo("分到「" + groupName + "」")).inRoot(isDialog()).perform(click());
            confirm();
            QuestionRepository.QuestionBank bank = awaitBank();
            assertEquals(groupName, awaitGroup(bank.getId()).name);
            Question question = QuestionRepository.load(context, bank.getId()).get(0);
            try (InputStream image = QuestionImageStore.open(context, bank.getId(), question.getImage())) {
                Bitmap bitmap = android.graphics.BitmapFactory.decodeStream(image);
                assertNotNull(bitmap);
                assertEquals(4, bitmap.getWidth());
                bitmap.recycle();
            }
        } finally {
            assertTrue(zip.delete());
        }
    }

    @Test public void externalSendJsonCanCreateGroupAndRejectEmptyName() throws Exception {
        file = new File(file.getParentFile(), name + ".json");
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(json(false).getBytes(StandardCharsets.UTF_8));
        }
        startExternal(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri()));
        awaitDisplay("选择导入分组", true);
        onData(equalTo("新建分组")).inRoot(isDialog()).perform(click());
        confirm();
        onView(withHint("分组名称")).inRoot(isDialog()).check(matches(isDisplayed()));
        assertNull(findBank());
        String groupName = name + " new";
        onView(withHint("分组名称")).inRoot(isDialog()).perform(replaceText(groupName), closeSoftKeyboard());
        confirm();
        QuestionRepository.QuestionBank bank = awaitBank();
        assertEquals(groupName, awaitGroup(bank.getId()).name);
    }

    @Test public void downloadLibraryCanConfirmUngroupedAndSelectImportedBank() throws Exception {
        writeZip(file, true);
        archive = DownloadArchiveStore.saveExport(context, "", new QuestionBankPackageManager
                .ExportedPackage(file, file.getName()));
        try (ActivityScenario<QuestionBankActivity> scenario = ActivityScenario.launch(QuestionBankActivity.class)) {
            onView(withText("导入题库")).perform(click());
            onData(equalTo("从下载库导入")).inRoot(isDialog()).perform(click());
            onView(withText(archive.getDisplayName())).perform(click());
            awaitDisplay("选择导入分组", true);
            onData(equalTo("不分组")).inRoot(isDialog()).check(matches(isDisplayed()));
            confirm();
            QuestionRepository.QuestionBank bank = awaitBank();
            onView(withText("当前题库")).check(matches(isDisplayed()));
            assertEquals(bank.getId(), context.getSharedPreferences(MainActivity.PREF_NAME, Context.MODE_PRIVATE)
                    .getString(MainActivity.KEY_SELECTED_BANK, ""));
            assertNull(QuestionBankImportDestination.loadGroups(context).groupOf(bank.getId()));
        }
    }

    @Test public void wechatEntryExplainsWhatToDoWhenWechatIsUnavailable() {
        org.junit.Assume.assumeTrue(
                context.getPackageManager().getLaunchIntentForPackage("com.tencent.mm") == null);
        try (ActivityScenario<QuestionBankActivity> scenario = ActivityScenario.launch(QuestionBankActivity.class)) {
            onView(withText("导入题库")).perform(click());
            onData(equalTo("从微信导入")).inRoot(isDialog()).perform(click());
            onView(withText("无法打开微信")).inRoot(isDialog()).check(matches(isDisplayed()));
            onView(withText(android.R.string.ok)).inRoot(isDialog()).perform(click());
        }
    }

    @Test public void rotationKeepsNewGroupDraftAndCancelDoesNotSave() throws Exception {
        writeZip(file, true);
        Intent intent = new Intent(Intent.ACTION_VIEW).setClass(context, ImportQuestionBankActivity.class)
                .setDataAndType(uri(), "application/zip");
        try (ActivityScenario<ImportQuestionBankActivity> scenario = ActivityScenario.launchActivityForResult(intent)) {
            awaitDisplay("选择导入分组", true);
            onData(equalTo("新建分组")).inRoot(isDialog()).perform(click());
            onView(withHint("分组名称")).inRoot(isDialog()).perform(replaceText(name), closeSoftKeyboard());
            scenario.recreate();
            onView(withHint("分组名称")).inRoot(isDialog()).check(matches(withText(name)));
            onView(withText(android.R.string.cancel)).inRoot(isDialog()).perform(click());
            assertEquals(Activity.RESULT_CANCELED, scenario.getResult().getResultCode());
            assertNull(findBank());
            assertEquals(oldGroups, preferences.getString(QuestionBankGroups.PREF_KEY, "{}"));
        }
    }

    @Test public void invalidZipShowsErrorWithoutSavingBankOrGroup() throws Exception {
        writeZip(file, false); // The JSON points at an image that isn't in the archive.
        ClipData clip = ClipData.newRawUri("test bank", uri());
        Intent share = new Intent(Intent.ACTION_SEND).setType("application/zip");
        share.setClipData(clip);
        startExternal(share);
        onView(withText("返回")).inRoot(isDialog()).perform(click());
        assertNull(findBank());
        assertEquals(oldGroups, preferences.getString(QuestionBankGroups.PREF_KEY, "{}"));
    }

    private Uri uri() {
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
    }

    private void startExternal(Intent intent) {
        context.startActivity(intent.setClass(context, ExternalImportActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private void writeZip(File destination, boolean includeImage) throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(destination))) {
            zip.putNextEntry(new ZipEntry("question-bank.json"));
            zip.write(json(true).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            if (includeImage) {
                zip.putNextEntry(new ZipEntry("image/q1.png"));
                Bitmap bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(0xff2563eb);
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, zip));
                bitmap.recycle();
                zip.closeEntry();
            }
        }
    }

    private String json(boolean withImage) {
        return "{\"name\":\"" + name + "\",\"questions\":[{\"id\":\"q1\",\"stem\":\"测试题\","
                + "\"type\":\"fill_blank\",\"answers\":[\"测试\"],\"options\":[],\"image\":"
                + (withImage ? "\"image/q1.png\"" : "null") + "}]}";
    }

    private static void awaitDisplay(String label, boolean dialog) {
        Throwable last = null;
        for (int i = 0; i < 60; i++) {
            try {
                androidx.test.espresso.ViewInteraction target = onView(withText(label));
                if (dialog) target.inRoot(isDialog());
                target.check(matches(isDisplayed()));
                return;
            } catch (androidx.test.espresso.NoMatchingViewException
                     | androidx.test.espresso.NoActivityResumedException | AssertionError error) {
                last = error;
                SystemClock.sleep(100);
            }
        }
        throw new AssertionError("Never displayed " + label, last);
    }

    private static void confirm() {
        onView(withText("确认导入")).inRoot(isDialog()).perform(click());
    }

    private QuestionRepository.QuestionBank findBank() {
        for (QuestionRepository.QuestionBank bank : QuestionRepository.getQuestionBanks(context)) {
            if (name.equals(bank.getDisplayName())) return bank;
        }
        return null;
    }

    private QuestionRepository.QuestionBank awaitBank() {
        for (int i = 0; i < 60; i++) {
            QuestionRepository.QuestionBank bank = findBank();
            if (bank != null) return bank;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Bank was not saved");
    }

    private QuestionBankGroups.Group awaitGroup(String id) {
        for (int i = 0; i < 60; i++) {
            QuestionBankGroups.Group group = QuestionBankImportDestination.loadGroups(context).groupOf(id);
            if (group != null) return group;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Bank was not assigned to a group");
    }
}
