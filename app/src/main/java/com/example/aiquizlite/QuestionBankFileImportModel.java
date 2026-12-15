package com.example.aiquizlite;

import android.app.Application;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import org.json.JSONArray;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reads once from the sending app and keeps an unsaved ZIP across Activity recreation. */
public class QuestionBankFileImportModel extends AndroidViewModel {
    final MutableLiveData<Result> result = new MutableLiveData<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private QuestionBankPackageManager.PreparedPackage prepared; // worker-owned
    private String progress;
    private JSONArray preparedJson; // worker-owned
    private String preparedJsonName;

    public QuestionBankFileImportModel(Application application) {
        super(application);
    }

    boolean isRunning() {
        return progress != null;
    }

    boolean isSaving() {
        return "正在保存题库…".equals(progress);
    }

    String progress() {
        return progress;
    }

    void stopProgress() {
        progress = null;
    }

    void consumeResult() {
        result.setValue(null);
    }

    void readFile(Uri uri, String declaredType, String knownName) {
        run("正在读取题库…", value -> {
            closePrepared();
            String displayName = knownName != null ? knownName : resolveDisplayName(uri);
            ExternalImportRules.Destination format = ExternalImportRules.resolve(
                    declaredType, displayName, true, null);
            if (format == ExternalImportRules.Destination.QUESTION_BANK_AUTO) {
                String providerType = getApplication().getContentResolver().getType(uri);
                if (providerType != null) {
                    format = ExternalImportRules.resolve(providerType, displayName, true, null);
                }
            }
            if (format == ExternalImportRules.Destination.UNSUPPORTED) {
                throw new IllegalArgumentException("仅支持导入 JSON / ZIP 题库，不支持 TXT、PDF 或 Word 在线转换");
            }

            try (InputStream source = getApplication().getContentResolver().openInputStream(uri)) {
                if (source == null) throw new IllegalArgumentException("无法读取文件");
                BufferedInputStream input = new BufferedInputStream(source);
                input.mark(4);
                int first = input.read();
                int second = input.read();
                input.reset();
                if (ExternalImportRules.shouldReadZip(format, first, second)) {
                    prepared = QuestionBankPackageManager.preparePackage(getApplication(), input);
                    value.displayName = prepared.displayName();
                    value.questionCount = prepared.questionCount();
                } else {
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (output.size() + count > 4 * 1024 * 1024) {
                            throw new IllegalArgumentException("题库 JSON 不能超过 4MB");
                        }
                        output.write(buffer, 0, count);
                    }
                    readJson(output.toString(StandardCharsets.UTF_8.name()), displayName, value);
                }
            } catch (Exception error) {
                closePrepared();
                throw error;
            }
        });
    }

    void readText(String raw, String fallbackName) {
        run("正在读取题库…", value -> readJson(raw, fallbackName, value));
    }

    private void readJson(String raw, String fallbackName, Result value) throws Exception {
        JSONArray questions = QuestionRepository.normalizeImportedJson(raw);
        if (questions.length() == 0) throw new IllegalArgumentException("题库没有题目");
        preparedJsonName = QuestionRepository.resolveDisplayNameFromRawJson(raw,
                ExternalImportRules.bankNameFromFile(fallbackName));
        QuestionRepository.parsePackagedQuestions(questions, preparedJsonName);
        preparedJson = questions;
        value.displayName = preparedJsonName;
        value.questionCount = questions.length();
    }

    void save(QuestionBankImportDestination destination) {
        run("正在保存题库…", value -> {
            destination.validate(getApplication());
            QuestionRepository.QuestionBank bank;
            if (prepared != null) {
                try {
                    bank = QuestionBankPackageManager.savePreparedPackage(getApplication(), prepared);
                } finally {
                    closePrepared();
                }
            } else {
                if (preparedJson == null) throw new IllegalStateException("题库尚未读取，请重新选择文件");
                bank = QuestionRepository.importQuestionBank(getApplication(), preparedJsonName, preparedJson);
                closePrepared();
            }
            try {
                destination.assign(getApplication(), bank.getId());
            } catch (Exception error) {
                QuestionRepository.deleteQuestionBank(getApplication(), bank.getId());
                throw error;
            }
            value.bank = bank;
        });
    }

    private void closePrepared() {
        preparedJson = null;
        preparedJsonName = null;
        if (prepared != null) {
            prepared.close();
            prepared = null;
        }
    }

    private String resolveDisplayName(Uri uri) {
        try (Cursor cursor = getApplication().getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                String name = index < 0 ? null : cursor.getString(index);
                if (name != null && !name.trim().isEmpty()) return name;
            }
        } catch (RuntimeException ignored) {
            // Try the URI's filename for file providers that don't expose metadata.
        }
        return uri.getLastPathSegment();
    }

    private void run(String label, Work work) {
        if (isRunning()) return;
        progress = label;
        consumeResult();
        executor.execute(() -> {
            Result value = new Result();
            try {
                work.run(value);
            } catch (Exception error) {
                value = new Result();
                value.error = error.getMessage() == null ? "无法导入题库，请重新选择文件" : error.getMessage();
            }
            result.postValue(value);
        });
    }

    @Override
    protected void onCleared() {
        executor.execute(this::closePrepared);
        executor.shutdown();
        super.onCleared();
    }

    private interface Work {
        void run(Result value) throws Exception;
    }

    static final class Result {
        String displayName;
        int questionCount;
        String error;
        QuestionRepository.QuestionBank bank;
    }
}
