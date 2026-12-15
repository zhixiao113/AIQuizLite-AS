package com.example.aiquizlite;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.CircularProgressIndicator;

/** Handles only incoming shares and files already present in the download library. */
public class ImportQuestionBankActivity extends AppCompatActivity {
    static final String EXTRA_ARCHIVE_NAME = "download_archive_name";
    private QuestionBankFileImportModel model;
    private CircularProgressIndicator spinner;
    private TextView title;
    private TextView detail;
    private OnBackPressedCallback savingBackGuard;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        model = new ViewModelProvider(this).get(QuestionBankFileImportModel.class);
        buildLayout();
        savingBackGuard = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                // Let the local save and group assignment finish together.
            }
        };
        getOnBackPressedDispatcher().addCallback(this, savingBackGuard);
        model.result.observe(this, this::renderResult);

        if (savedInstanceState == null) {
            Intent intent = getIntent();
            Uri uri = ExternalImportActivity.findSharedUri(intent);
            CharSequence sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (uri != null) {
                model.readFile(uri, intent.getType(), intent.getStringExtra(EXTRA_ARCHIVE_NAME));
            } else if (ExternalImportRules.resolve(null, null, false, sharedText)
                    == ExternalImportRules.Destination.QUESTION_BANK_JSON) {
                model.readText(sharedText.toString(), "分享的题库");
            } else {
                finish();
            }
        } else if (!model.isRunning() && model.result.getValue() == null) {
            // Process death can't safely resume a transient URI grant or a local save.
            finish();
        }
        renderProgress();
    }

    private void renderResult(QuestionBankFileImportModel.Result result) {
        if (result == null || isFinishing()) return;
        model.stopProgress();
        renderProgress();
        if (result.error != null) {
            title.setText("导入失败");
            detail.setText(result.error);
            showError();
        } else if (result.bank != null) {
            model.consumeResult();
            completeImport(result.bank);
        } else {
            title.setText("题库已读取");
            detail.setText(result.displayName + " · " + result.questionCount + " 道题");
            if (getSupportFragmentManager().findFragmentByTag(ImportDestinationDialog.TAG) == null) {
                ImportDestinationDialog.create(result.displayName, result.questionCount)
                        .showNow(getSupportFragmentManager(), ImportDestinationDialog.TAG);
            }
        }
    }

    private void showError() {
        if (getSupportFragmentManager().findFragmentByTag(ImportErrorDialog.TAG) == null) {
            ImportErrorDialog.create(detail.getText().toString())
                    .showNow(getSupportFragmentManager(), ImportErrorDialog.TAG);
        }
    }

    void confirmDestination(QuestionBankImportDestination destination) {
        if (model.isRunning()) return;
        model.save(destination);
        renderProgress();
    }

    void cancelDestination() {
        finish();
    }

    private void renderProgress() {
        boolean working = model.isRunning();
        savingBackGuard.setEnabled(model.isSaving());
        spinner.setVisibility(working ? View.VISIBLE : View.GONE);
        if (working) {
            title.setText(model.progress());
            detail.setText(model.isSaving() ? "正在保存题目和分组" : "正在检查题目和图片");
        }
    }

    private void completeImport(QuestionRepository.QuestionBank bank) {
        getSharedPreferences(MainActivity.PREF_NAME, MODE_PRIVATE)
                .edit().putString(MainActivity.KEY_SELECTED_BANK, bank.getId()).apply();
        Toast.makeText(this, "已导入：" + bank.getDisplayName(), Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK, new Intent().putExtra(
                DownloadLibraryActivity.EXTRA_IMPORTED_BANK_ID, bank.getId()));
        finish();
    }

    private void buildLayout() {
        FrameLayout background = new FrameLayout(this);
        background.setBackgroundColor(getColor(R.color.brand_surface));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(20), dp(24), dp(20), dp(24));
        card.setBackgroundResource(R.drawable.card_background);
        FrameLayout.LayoutParams cardLayout = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        cardLayout.setMargins(dp(24), dp(24), dp(24), dp(24));
        background.addView(card, cardLayout);

        spinner = new CircularProgressIndicator(this);
        spinner.setIndicatorSize(dp(36));
        spinner.setIndicatorColor(getColor(R.color.brand_primary));
        spinner.setTrackColor(getColor(R.color.brand_primary_soft));
        spinner.setIndeterminate(true);
        spinner.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(spinner);

        title = new TextView(this);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(getColor(R.color.brand_ink));
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setTextSize(20);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams titleLayout = new LinearLayout.LayoutParams(-1, -2);
        titleLayout.topMargin = dp(10);
        card.addView(title, titleLayout);
        detail = new TextView(this);
        detail.setGravity(Gravity.CENTER);
        detail.setTextColor(getColor(R.color.brand_text_secondary));
        detail.setTextSize(14);
        LinearLayout.LayoutParams detailLayout = new LinearLayout.LayoutParams(-1, -2);
        detailLayout.topMargin = dp(6);
        card.addView(detail, detailLayout);
        setContentView(background);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    public static class ImportErrorDialog extends androidx.fragment.app.DialogFragment {
        static final String TAG = "question_bank_import_error";

        static ImportErrorDialog create(String message) {
            ImportErrorDialog fragment = new ImportErrorDialog();
            Bundle arguments = new Bundle();
            arguments.putString("message", message);
            fragment.setArguments(arguments);
            return fragment;
        }

        @Override
        public android.app.Dialog onCreateDialog(Bundle state) {
            return new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                    .setTitle("导入失败")
                    .setMessage(requireArguments().getString("message"))
                    .setPositiveButton("返回", (dialog, which) -> requireActivity().finish())
                    .create();
        }

        @Override
        public void onCancel(android.content.DialogInterface dialog) {
            super.onCancel(dialog);
            requireActivity().finish();
        }
    }
}
