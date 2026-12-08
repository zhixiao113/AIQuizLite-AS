package com.example.aiquizlite;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

/** Saved exams for the selected bank, including unfinished attempts. */
public class MockHistoryActivity extends AppCompatActivity {
    private String questionBankId;
    private String questionBankName;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_daily_history);
        QuestionRepository.QuestionBank bank = QuestionRepository.findQuestionBank(this,
                getIntent().getStringExtra(QuizActivity.EXTRA_QUESTION_BANK));
        questionBankId = bank.getId();
        questionBankName = bank.getDisplayName();
        ((TextView) findViewById(R.id.historyTitleText)).setText("模拟考试记录");
        ((TextView) findViewById(R.id.historySubtitleText))
                .setText("点击未完成记录继续考试；点击已交卷记录查看成绩与逐题解析。");
        ((TextView) findViewById(R.id.historyEmptyText)).setText("暂无模拟考试记录");
    }

    @Override
    protected void onResume() {
        super.onResume();
        List<MockExamAttempt> attempts = new MockExamStore(this).getAttempts(questionBankId);
        ((TextView) findViewById(R.id.historySummaryText))
                .setText(questionBankName + " · 共 " + attempts.size() + " 次");
        findViewById(R.id.historyEmptyText).setVisibility(attempts.isEmpty() ? View.VISIBLE : View.GONE);
        LinearLayout container = findViewById(R.id.historyRecordsContainer);
        container.removeAllViews();
        for (MockExamAttempt attempt : attempts) container.addView(createRow(attempt));
    }

    private View createRow(MockExamAttempt attempt) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setBackgroundResource(R.drawable.card_background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        row.setLayoutParams(params);

        TextView title = new TextView(this);
        title.setText((attempt.isCompleted() ? "已交卷" : "进行中") + " · "
                + android.text.format.DateFormat.format("MM-dd HH:mm", attempt.getCreatedAt()));
        title.setTextSize(15);
        title.setTextColor(getColor(R.color.brand_ink));
        TextView detail = new TextView(this);
        detail.setText(attempt.isCompleted()
                ? attempt.getScore() + " 分 · 答对 " + attempt.getCorrectCount()
                        + " 题 · 答错 " + attempt.getWrongCount() + " 题 · 未作答 " + attempt.getUnansweredCount() + " 题"
                : "已答 " + (attempt.getItems().size() - attempt.getUnansweredCount())
                        + "/" + attempt.getItems().size() + " 题 · 当前第 " + (attempt.getCurrentIndex() + 1) + " 题");
        detail.setTextSize(14);
        detail.setTextColor(getColor(R.color.brand_text_secondary));
        detail.setPadding(0, dp(6), 0, 0);
        row.addView(title);
        row.addView(detail);
        row.setFocusable(true);
        row.setContentDescription(title.getText() + "，" + detail.getText());
        row.setOnClickListener(view -> {
            Intent intent = new Intent(this, attempt.isCompleted() ? MockResultActivity.class : QuizActivity.class);
            intent.putExtra(QuizActivity.EXTRA_MOCK_ATTEMPT_ID, attempt.getId());
            intent.putExtra(QuizActivity.EXTRA_QUESTION_BANK, questionBankId);
            intent.putExtra(QuizActivity.EXTRA_MODE, QuizActivity.MODE_MOCK);
            startActivity(intent);
        });
        return row;
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }
}
