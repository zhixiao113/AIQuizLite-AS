package com.example.aiquizlite;

import android.Manifest;
import android.content.ClipData;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class QuestionBankActivity extends AppCompatActivity {
    private static final long DRAG_HOLD_MS = 900L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<QuestionRepository.QuestionBank> currentBanks = new ArrayList<>();
    private final Set<String> checkedBankIds = new LinkedHashSet<>();
    private final ExecutorService packageExecutor = Executors.newSingleThreadExecutor();
    private final ActivityResultLauncher<Intent> libraryImportLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    this::handleLibraryImportResult
            );
    private final ActivityResultLauncher<String> storagePermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    this::handleStoragePermissionResult
            );
    private final ActivityResultLauncher<String> saveZipLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.CreateDocument("application/zip"),
                    this::handleSaveDestination
            );

    private ScrollView scrollView;
    private LinearLayout cardsContainer;
    private EditText bankSearch;
    private TextView pageTitle, manageButton, importButton, currentTitle, practiceButton;
    private TextView batchSelection, batchMove, batchNew;
    private ImageButton backButton, clearSearchButton;
    private LinearLayout currentCard, batchBar;
    private boolean managing;
    private String searchOnRestore = "";
    private QuestionBankGroups bankGroups = new QuestionBankGroups();
    private String selectedQuestionBankId;
    private boolean hasResumed;
    private View draggingRow;
    private float dragStartRawY;
    private float dragStartElevation;
    private int dragFromIndex = -1;
    private int dragTargetIndex = -1;
    private boolean dragging;
    private int touchSlop;
    private boolean packageOperationRunning;
    private QuestionBankPackageManager.ExportedPackage pendingExport;
    private QuestionRepository.QuestionBank pendingPermissionBank;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        selectedQuestionBankId = getIntent().getStringExtra(QuizActivity.EXTRA_QUESTION_BANK);
        if (selectedQuestionBankId == null) {
            selectedQuestionBankId = getSharedPreferences(MainActivity.PREF_NAME, MODE_PRIVATE)
                    .getString(MainActivity.KEY_SELECTED_BANK, null);
        }
        if (savedInstanceState != null) {
            managing = savedInstanceState.getBoolean("manage_banks");
            searchOnRestore = savedInstanceState.getString("bank_search", "");
            selectedQuestionBankId = savedInstanceState.getString("active_bank", selectedQuestionBankId);
            ArrayList<String> checked = savedInstanceState.getStringArrayList("checked_banks");
            if (checked != null) checkedBankIds.addAll(checked);
        }
        buildLayout();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (managing) setManaging(false);
                else finish();
            }
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("manage_banks", managing);
        state.putString("bank_search", bankSearch.getText().toString());
        state.putString("active_bank", selectedQuestionBankId);
        state.putStringArrayList("checked_banks", new ArrayList<>(checkedBankIds));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasResumed) {
            // An incoming Android share can import a bank without an Activity result here.
            selectedQuestionBankId = getSharedPreferences(MainActivity.PREF_NAME, MODE_PRIVATE)
                    .getString(MainActivity.KEY_SELECTED_BANK, selectedQuestionBankId);
        }
        hasResumed = true;
        QuestionRepository.resetCache();
        renderCards();
    }

    private void buildLayout() {
        LinearLayout root = column();
        root.setBackgroundColor(getColor(R.color.brand_surface));
        root.setFocusableInTouchMode(true);
        setContentView(root);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        androidx.core.view.WindowCompat.getInsetsController(getWindow(), root)
                .setAppearanceLightNavigationBars(true);

        LinearLayout header = line();
        header.setPadding(dp(10), 0, dp(12), 0);
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(60)));
        backButton = iconButton(R.drawable.ic_bank_back, "返回", R.color.brand_ink);
        backButton.setOnClickListener(view -> {
            if (managing) setManaging(false);
            else finish();
        });
        header.addView(backButton, new LinearLayout.LayoutParams(dp(44), dp(48)));
        pageTitle = label("总题库", 23, R.color.brand_ink, true);
        ViewCompat.setAccessibilityHeading(pageTitle, true);
        header.addView(pageTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        manageButton = textAction("管理", false);
        manageButton.setOnClickListener(view -> setManaging(!managing));
        header.addView(manageButton, new LinearLayout.LayoutParams(-2, dp(48)));

        LinearLayout toolbar = line();
        toolbar.setPadding(dp(18), 0, dp(18), dp(9));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout searchBox = line();
        searchBox.setBackground(panel(R.color.brand_card, R.color.brand_border, 12));
        searchBox.setPadding(dp(10), 0, dp(4), 0);
        toolbar.addView(searchBox, new LinearLayout.LayoutParams(0, -2, 1f));
        searchBox.addView(iconView(R.drawable.ic_editor_search, R.color.brand_text_secondary, 18));
        bankSearch = new EditText(this);
        bankSearch.setSingleLine(true);
        bankSearch.setSaveEnabled(false);
        bankSearch.setHint("搜索题库");
        bankSearch.setTextSize(14);
        bankSearch.setTextColor(getColor(R.color.brand_ink));
        bankSearch.setHintTextColor(getColor(R.color.brand_text_secondary));
        bankSearch.setBackgroundColor(Color.TRANSPARENT);
        bankSearch.setPadding(dp(7), 0, 0, 0);
        bankSearch.setMinHeight(dp(48));
        bankSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        bankSearch.setOnEditorActionListener((view, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard();
            return true;
        });
        searchBox.addView(bankSearch, new LinearLayout.LayoutParams(0, -2, 1f));
        clearSearchButton = iconButton(R.drawable.ic_bank_close, "清空搜索", R.color.brand_text_secondary);
        clearSearchButton.setOnClickListener(view -> bankSearch.setText(""));
        searchBox.addView(clearSearchButton, new LinearLayout.LayoutParams(dp(44), dp(48)));

        importButton = textAction("导入题库", true);
        importButton.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_bank_add, 0, 0, 0);
        importButton.setCompoundDrawableTintList(ColorStateList.valueOf(Color.WHITE));
        importButton.setCompoundDrawablePadding(dp(3));
        LinearLayout.LayoutParams importParams = new LinearLayout.LayoutParams(-2, dp(48));
        importParams.setMarginStart(dp(8));
        toolbar.addView(importButton, importParams);
        importButton.setOnClickListener(view -> new AlertDialog.Builder(this)
                .setTitle("导入题库")
                .setItems(new String[]{"从微信导入", "从下载库导入"}, (dialog, which) -> {
                    if (which == 0) openWeChatForImport();
                    else openDownloadLibraryForImport();
                }).setNegativeButton(android.R.string.cancel, null).show());

        currentCard = line();
        currentCard.setPadding(dp(11), dp(7), dp(7), dp(7));
        currentCard.setBackground(panel(R.color.brand_primary_soft, R.color.brand_primary_border, 14));
        LinearLayout.LayoutParams currentParams = new LinearLayout.LayoutParams(-1, -2);
        currentParams.setMargins(dp(18), dp(1), dp(18), dp(4));
        root.addView(currentCard, currentParams);
        currentCard.addView(tile(R.drawable.ic_bank_play, R.color.brand_primary, 36));
        LinearLayout currentCopy = column();
        currentCopy.setPaddingRelative(dp(9), 0, dp(3), 0);
        currentCopy.addView(label("当前题库", 11, R.color.brand_primary_dark, true));
        currentTitle = label("", 13, R.color.brand_ink, true);
        currentTitle.setMaxLines(2);
        currentTitle.setEllipsize(TextUtils.TruncateAt.END);
        currentCopy.addView(currentTitle);
        currentCard.addView(currentCopy, new LinearLayout.LayoutParams(0, -2, 1f));
        practiceButton = textAction("继续练习", false);
        practiceButton.setTextSize(12);
        practiceButton.setOnClickListener(view -> {
            hideKeyboard();
            startActivity(new Intent(this, QuizActivity.class)
                    .putExtra(QuizActivity.EXTRA_MODE, QuizActivity.MODE_DAILY)
                    .putExtra(QuizActivity.EXTRA_QUESTION_BANK, selectedQuestionBankId));
        });
        currentCard.addView(practiceButton, new LinearLayout.LayoutParams(-2, dp(46)));

        scrollView = new ScrollView(this);
        scrollView.setClipToPadding(false);
        root.addView(scrollView, new LinearLayout.LayoutParams(-1, 0, 1f));
        cardsContainer = column();
        cardsContainer.setPadding(dp(18), 0, dp(18), dp(13));
        scrollView.addView(cardsContainer, new ScrollView.LayoutParams(-1, -2));

        batchBar = column();
        batchBar.setPadding(dp(18), 0, dp(18), dp(8));
        batchBar.setBackgroundColor(getColor(R.color.brand_card));
        root.addView(batchBar, new LinearLayout.LayoutParams(-1, -2));
        addDivider(batchBar);
        batchSelection = label("", 12, R.color.brand_ink, true);
        batchSelection.setPadding(0, dp(6), 0, dp(6));
        batchBar.addView(batchSelection);
        LinearLayout batchActions = line();
        batchBar.addView(batchActions, new LinearLayout.LayoutParams(-1, -2));
        batchMove = textAction("移动到分组", false);
        batchMove.setBackground(ripple(panel(R.color.brand_card, R.color.brand_primary_border, 11), 11));
        batchMove.setOnClickListener(view -> { hideKeyboard(); showGroupDestination(new ArrayList<>(checkedBankIds)); });
        LinearLayout.LayoutParams moveParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
        moveParams.setMarginEnd(dp(8));
        batchActions.addView(batchMove, moveParams);
        batchNew = textAction("新建分组", true);
        batchNew.setOnClickListener(view -> { hideKeyboard(); showGroupNameDialog(null, new ArrayList<>(checkedBankIds)); });
        batchActions.addView(batchNew, new LinearLayout.LayoutParams(0, dp(48), 1f));
        updateBatchActions();

        root.requestFocus();
        bankSearch.setText(searchOnRestore);
        bankSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                scrollView.scrollTo(0, 0);
                renderBankList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager manager =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(bankSearch.getWindowToken(), 0);
        bankSearch.clearFocus();
    }

    private void setManaging(boolean value) {
        if (managing == value) return;
        hideKeyboard();
        managing = value;
        checkedBankIds.clear();
        if (bankSearch.length() > 0) bankSearch.setText("");
        else renderBankList();
        scrollView.scrollTo(0, 0);
    }

    private void updateBatchActions() {
        boolean enabled = !checkedBankIds.isEmpty();
        batchSelection.setText("已选 " + checkedBankIds.size() + " 个题库");
        batchMove.setEnabled(enabled);
        batchNew.setEnabled(enabled);
        batchMove.setAlpha(enabled ? 1f : .55f);
        batchNew.setAlpha(enabled ? 1f : .55f);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout line() {
        LinearLayout view = new LinearLayout(this);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private TextView label(CharSequence value, int size, @ColorRes int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(getColor(color));
        if (bold) view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        return view;
    }

    private GradientDrawable panel(@ColorRes int color, @ColorRes int border, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(color));
        bg.setCornerRadius(dp(radius));
        if (border != 0) bg.setStroke(dp(1), getColor(border));
        return bg;
    }

    private ImageView iconView(@DrawableRes int drawable, @ColorRes int color, int size) {
        ImageView image = new ImageView(this);
        image.setImageResource(drawable);
        image.setImageTintList(ColorStateList.valueOf(getColor(color)));
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return image;
    }

    private ImageButton iconButton(@DrawableRes int drawable, String description, @ColorRes int color) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(drawable);
        button.setImageTintList(ColorStateList.valueOf(getColor(color)));
        button.setContentDescription(description);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setPadding(0, 0, 0, 0);
        button.setBackground(ripple(null, 11));
        return button;
    }

    private FrameLayout tile(@DrawableRes int drawable, @ColorRes int color, int size) {
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(panel(color == R.color.brand_text_secondary
                ? R.color.brand_card_hover : R.color.brand_primary_soft, 0, 8));
        tile.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        tile.addView(iconView(drawable, color, 18), new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        return tile;
    }

    private android.graphics.drawable.RippleDrawable ripple(android.graphics.drawable.Drawable bg, int radius) {
        return new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x152563eb), bg, panel(R.color.brand_card, 0, radius));
    }

    private TextView textAction(String value, boolean primary) {
        TextView view = label(value, 14, primary ? android.R.color.white : R.color.brand_primary_dark, true);
        view.setBackground(ripple(primary ? panel(R.color.brand_primary, 0, 11) : null, 11));
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(44));
        view.setPaddingRelative(dp(10), 0, dp(10), 0);
        ViewCompat.setAccessibilityDelegate(view, new AccessibilityDelegateCompat() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName());
            }
        });
        return view;
    }

    private void renderCards() {
        currentBanks.clear();
        currentBanks.addAll(QuestionRepository.getQuestionBanks(this));
        QuestionRepository.QuestionBank selectedBank =
                QuestionRepository.findQuestionBank(this, selectedQuestionBankId);
        selectedQuestionBankId = selectedBank.getId();
        persistSelectedQuestionBankId();

        bankGroups = QuestionBankGroups.decode(getSharedPreferences("question_repository", MODE_PRIVATE)
                .getString(QuestionBankGroups.PREF_KEY, "{}"));
        List<String> ids = getBankIds(currentBanks);
        if (bankGroups.retainBanks(ids)) saveGroups();
        checkedBankIds.retainAll(ids);
        renderBankList();
    }

    private List<String> getBankIds(List<QuestionRepository.QuestionBank> banks) {
        List<String> ids = new ArrayList<>();
        for (QuestionRepository.QuestionBank bank : banks) ids.add(bank.getId());
        return ids;
    }

    private void saveGroups() {
        getSharedPreferences("question_repository", MODE_PRIVATE).edit()
                .putString(QuestionBankGroups.PREF_KEY, bankGroups.encode()).apply();
    }

    private void renderBankList() {
        String query = bankSearch.getText().toString().trim();
        pageTitle.setText(managing ? "管理题库" : "总题库");
        manageButton.setText(managing ? "完成" : "管理");
        backButton.setImageResource(managing ? R.drawable.ic_bank_close : R.drawable.ic_bank_back);
        backButton.setContentDescription(managing ? "退出管理" : "返回");
        importButton.setVisibility(managing ? View.GONE : View.VISIBLE);
        clearSearchButton.setVisibility(bankSearch.length() == 0 ? View.GONE : View.VISIBLE);
        currentCard.setVisibility(managing || !query.isEmpty() ? View.GONE : View.VISIBLE);
        batchBar.setVisibility(managing ? View.VISIBLE : View.GONE);
        getWindow().setNavigationBarColor(getColor(managing ? R.color.brand_card : R.color.brand_surface));
        updateBatchActions();
        cardsContainer.removeAllViews();

        QuestionRepository.QuestionBank active = null;
        Map<String, List<QuestionRepository.QuestionBank>> members = new HashMap<>();
        List<QuestionRepository.QuestionBank> ungrouped = new ArrayList<>();
        List<QuestionRepository.QuestionBank> hits = new ArrayList<>();
        for (QuestionRepository.QuestionBank bank : currentBanks) {
            if (bank.getId().equals(selectedQuestionBankId)) active = bank;
            QuestionBankGroups.Group group = bankGroups.groupOf(bank.getId());
            if (group == null) ungrouped.add(bank);
            else members.computeIfAbsent(group.id, id -> new ArrayList<>()).add(bank);
            if (!query.isEmpty() && QuestionBankGroups.matches(bank.getDisplayName(), query)) hits.add(bank);
        }
        if (active != null && currentCard.getVisibility() == View.VISIBLE) {
            currentTitle.setText(active.getDisplayName());
            boolean resumes = new GeneralSettingsStore(this).shouldResumeDailyPractice()
                    && new ProgressStore(this).hasDailySessionInProgress(active.getId());
            practiceButton.setText(resumes ? "继续练习" : "开始练习");
            practiceButton.setEnabled(active.getQuestionCount() > 0);
        }
        if (!query.isEmpty()) {
            addSectionHeading("搜索结果", hits.size() + " 个题库");
            addBanks(cardsContainer, hits, "没有匹配的题库");
            return;
        }

        List<QuestionBankGroups.Group> groups = bankGroups.all();
        if (managing) {
            TextView guide = label("勾选题库后可新建分组或移到现有分组。", 12, R.color.brand_primary_dark, false);
            guide.setPadding(dp(11), dp(8), dp(11), dp(8));
            guide.setBackground(panel(R.color.brand_primary_soft, 0, 10));
            cardsContainer.addView(guide, new LinearLayout.LayoutParams(-1, -2));
            for (QuestionBankGroups.Group group : groups) {
                List<QuestionRepository.QuestionBank> banks = members.get(group.id);
                if (banks == null || banks.isEmpty()) continue;
                addSectionHeading(group.name, banks.size() + " 个题库");
                addBanks(cardsContainer, banks, null);
            }
        } else if (!groups.isEmpty()) {
            addSectionHeading("分组", groups.size() + " 组");
            for (QuestionBankGroups.Group group : groups) {
                List<QuestionRepository.QuestionBank> banks = members.getOrDefault(group.id, java.util.Collections.emptyList());
                addGroup(group, banks);
            }
        }

        addSectionHeading("未分组", ungrouped.size() + " 个题库");
        addBanks(cardsContainer, ungrouped, "没有未分组的题库");
        if (!managing) {
            TextView guide = label("左滑可编辑、导出或删除 · 长按在当前组内排序", 11,
                    R.color.brand_text_secondary, false);
            guide.setPadding(dp(4), dp(12), dp(4), 0);
            cardsContainer.addView(guide, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void addGroup(QuestionBankGroups.Group group, List<QuestionRepository.QuestionBank> banks) {
        LinearLayout box = column();
        box.setBackground(panel(R.color.brand_card, group.expanded
                ? R.color.brand_primary_border : R.color.brand_border, 14));
        box.setClipToOutline(true);
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(-1, -2);
        boxParams.bottomMargin = dp(7);
        cardsContainer.addView(box, boxParams);
        LinearLayout header = line();
        header.setPaddingRelative(dp(1), dp(1), dp(1), 0);
        if (group.expanded) header.setBackground(panel(R.color.brand_primary_soft, 0, 0));
        box.addView(header, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout toggle = line();
        toggle.setMinimumHeight(dp(56));
        toggle.setPaddingRelative(dp(10), dp(7), dp(4), dp(7));
        toggle.setBackground(ripple(null, 12));
        FrameLayout folderTile = tile(R.drawable.ic_general_folder, R.color.brand_primary, 34);
        if (group.expanded) folderTile.setBackground(panel(R.color.brand_primary_border, 0, 8));
        toggle.addView(folderTile);
        LinearLayout copy = column();
        copy.setPaddingRelative(dp(9), 0, dp(3), 0);
        TextView name = label(group.name, 14, R.color.brand_ink, true);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(name);
        String count = banks.size() + " 个题库";
        copy.addView(label(count, 11, R.color.brand_text_secondary, false));
        toggle.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView arrow = iconView(R.drawable.ic_bank_chevron, R.color.brand_text_secondary, 17);
        if (group.expanded) arrow.setRotation(90);
        toggle.addView(arrow);
        toggle.setContentDescription((group.expanded ? "折叠 " : "展开 ") + group.name + "，" + count);
        toggle.setFocusable(true);
        toggle.setOnClickListener(view -> {
            group.expanded = !group.expanded;
            saveGroups();
            renderBankList();
        });
        header.addView(toggle, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageButton more = iconButton(R.drawable.ic_bank_more, "管理分组：" + group.name,
                R.color.brand_text_secondary);
        more.setOnClickListener(view -> showGroupMenu(group));
        header.addView(more, new LinearLayout.LayoutParams(dp(44), dp(48)));
        if (group.expanded) {
            LinearLayout gutter = column();
            gutter.setPaddingRelative(dp(11), 0, dp(1), dp(1));
            box.addView(gutter, new LinearLayout.LayoutParams(-1, -2));
            addBanks(gutter, banks, "此分组没有题库");
        }
    }

    private void addSectionHeading(String title, String detail) {
        LinearLayout heading = line();
        heading.setPadding(dp(2), dp(12), dp(2), dp(6));
        TextView name = label(title, 15, R.color.brand_ink, true);
        ViewCompat.setAccessibilityHeading(name, true);
        heading.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        heading.addView(label(detail, 11, R.color.brand_text_secondary, false));
        cardsContainer.addView(heading, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addBanks(LinearLayout parent, List<QuestionRepository.QuestionBank> banks, String empty) {
        LinearLayout section = column();
        if (parent == cardsContainer) {
            section.setBackground(panel(R.color.brand_card, R.color.brand_border, 14));
            section.setPadding(dp(1), dp(1), dp(1), dp(1));
            section.setClipToOutline(true);
        }
        parent.addView(section, new LinearLayout.LayoutParams(-1, -2));
        if (banks.isEmpty() && empty != null) {
            TextView label = label(empty, 13, R.color.brand_text_secondary, false);
            label.setPadding(dp(12), dp(12), dp(12), dp(12));
            section.addView(label);
        }
        for (int i = 0; i < banks.size(); i++) {
            QuestionRepository.QuestionBank bank = banks.get(i);
            boolean last = i == banks.size() - 1;
            section.addView(managing ? createSelectionRow(bank, last) : createBankRow(bank, last));
        }
    }

    private void addDivider(LinearLayout parent) {
        View rule = new View(this);
        rule.setBackgroundColor(getColor(R.color.brand_border_light));
        parent.addView(rule, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private View createSelectionRow(QuestionRepository.QuestionBank bank, boolean last) {
        LinearLayout stack = column();
        LinearLayout row = line();
        row.setMinimumHeight(dp(50));
        row.setPaddingRelative(dp(10), dp(4), dp(9), dp(4));
        row.setBackground(ripple(panel(R.color.brand_card, 0, 0), 0));
        androidx.appcompat.widget.AppCompatCheckBox check = new androidx.appcompat.widget.AppCompatCheckBox(this);
        check.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{getColor(R.color.brand_primary), getColor(R.color.brand_text_secondary)}));
        check.setContentDescription("选择 " + bank.getDisplayName());
        check.setChecked(checkedBankIds.contains(bank.getId()));
        check.setOnCheckedChangeListener((button, selected) -> {
            if (selected) checkedBankIds.add(bank.getId());
            else checkedBankIds.remove(bank.getId());
            updateBatchActions();
        });
        row.addView(check, new LinearLayout.LayoutParams(dp(38), dp(44)));
        row.addView(bankCopy(bank, false), new LinearLayout.LayoutParams(0, -2, 1f));
        row.setOnClickListener(view -> check.setChecked(!check.isChecked()));
        stack.addView(row, new LinearLayout.LayoutParams(-1, -2));
        if (!last) addDivider(stack);
        return stack;
    }

    private LinearLayout bankCopy(QuestionRepository.QuestionBank bank, boolean active) {
        LinearLayout copy = column();
        TextView name = label(bank.getDisplayName(), 13,
                active ? R.color.brand_primary_dark : R.color.brand_ink, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(name);
        String detail = bank.getQuestionCount() + " 题";
        if (bankSearch.length() > 0 && !bankSearch.getText().toString().trim().isEmpty()) {
            QuestionBankGroups.Group group = bankGroups.groupOf(bank.getId());
            detail += " · 分组：" + (group == null ? "未分组" : group.name);
        }
        copy.addView(label(detail, 11, R.color.brand_text_secondary, false));
        return copy;
    }

    private void showGroupDestination(List<String> ids) {
        if (ids.isEmpty()) return;
        List<QuestionBankGroups.Group> choices = bankGroups.all();
        String[] labels = new String[choices.size() + 2];
        labels[0] = "＋ 新建分组";
        labels[1] = "移出分组（放回未分组）";
        for (int i = 0; i < choices.size(); i++) labels[i + 2] = choices.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("移动 " + ids.size() + " 个题库到")
                .setItems(labels, (dialog, index) -> {
                    if (index == 0) showGroupNameDialog(null, ids);
                    else {
                        bankGroups.move(ids, index == 1 ? null : choices.get(index - 2));
                        checkedBankIds.clear();
                        saveGroups();
                        renderBankList();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showGroupMenu(QuestionBankGroups.Group group) {
        new AlertDialog.Builder(this).setTitle(group.name)
                .setItems(new String[]{"重命名", "解散分组"}, (dialog, index) -> {
                    if (index == 0) showGroupNameDialog(group, null);
                    else new AlertDialog.Builder(this)
                            .setTitle("解散分组？")
                            .setMessage("题库会回到未分组，刷题记录不会删除。")
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton("解散", (confirm, which) -> {
                                bankGroups.dissolve(group);
                                saveGroups();
                                renderBankList();
                            }).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showGroupNameDialog(QuestionBankGroups.Group group, List<String> ids) {
        if (group == null && (ids == null || ids.isEmpty())) return;
        EditText input = new EditText(this);
        input.setHint("分组名称");
        input.setSingleLine(true);
        if (group != null) {
            input.setText(group.name);
            input.selectAll();
        }
        LinearLayout inputBox = new LinearLayout(this);
        inputBox.setPadding(dp(24), 0, dp(24), 0);
        inputBox.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(group == null ? "新建分组" : "重命名分组")
                .setView(inputBox)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("保存", null)
                .create();
        input.requestFocus();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                String name = input.getText().toString();
                if (group == null) {
                    bankGroups.move(ids, bankGroups.create(name));
                    checkedBankIds.clear();
                } else bankGroups.rename(group, name);
                saveGroups();
                dialog.dismiss();
                renderBankList();
            } catch (IllegalArgumentException e) {
                input.setError(e.getMessage());
            }
        });
    }

    private View createBankRow(QuestionRepository.QuestionBank bank, boolean last) {
        FrameLayout row = new FrameLayout(this);
        row.setTag(bank);
        row.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        LinearLayout actions = line();
        FrameLayout.LayoutParams controls = new FrameLayout.LayoutParams(dp(216), -1, Gravity.END);
        row.addView(actions, controls);
        actions.setVisibility(View.INVISIBLE);
        addSwipeAction(actions, "编辑", R.color.brand_primary, () -> editBank(bank));
        addSwipeAction(actions, "导出", R.color.brand_primary_dark, () -> startAutomaticExport(bank));
        addSwipeAction(actions, "删除", R.color.brand_error_dark, () -> confirmDelete(bank));

        MaterialCardView card = new MaterialCardView(this);
        boolean active = bank.getId().equals(selectedQuestionBankId);
        card.setCardBackgroundColor(getColor(active ? R.color.brand_primary_soft : R.color.brand_card));
        card.setRadius(0);
        card.setCardElevation(0);
        card.setUseCompatPadding(false);
        card.setOnClickListener(view -> selectBank(bank));
        row.addView(card, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout stack = column();
        LinearLayout content = line();
        content.setMinimumHeight(dp(49));
        content.setPaddingRelative(dp(10), dp(5), dp(9), dp(5));
        FrameLayout tile = tile(R.drawable.ic_bank_file, R.color.brand_text_secondary, 29);
        LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(dp(29), dp(29));
        tileParams.setMarginEnd(dp(8));
        content.addView(tile, tileParams);
        content.addView(bankCopy(bank, active), new LinearLayout.LayoutParams(0, -2, 1f));
        if (active) {
            TextView flag = label("当前", 10, R.color.brand_primary_dark, true);
            flag.setBackground(panel(R.color.brand_primary_border, 0, 5));
            flag.setPadding(dp(5), dp(2), dp(5), dp(2));
            content.addView(flag);
        } else {
            content.addView(iconView(R.drawable.ic_bank_chevron, R.color.brand_text_secondary, 15));
        }
        stack.addView(content, new LinearLayout.LayoutParams(-1, -2));
        if (!last) addDivider(stack);
        card.addView(stack, new FrameLayout.LayoutParams(-1, -2));
        bindCardGestures(row, card, actions);
        ViewCompat.addAccessibilityAction(card, "编辑题库", (view, args) -> { editBank(bank); return true; });
        ViewCompat.addAccessibilityAction(card, "导出题库", (view, args) -> { startAutomaticExport(bank); return true; });
        ViewCompat.addAccessibilityAction(card, "删除题库", (view, args) -> { confirmDelete(bank); return true; });
        return row;
    }

    private void addSwipeAction(LinearLayout parent, String title, @ColorRes int color, Runnable action) {
        TextView button = label(title, 14, android.R.color.white, true);
        button.setGravity(Gravity.CENTER);
        button.setBackgroundColor(getColor(color));
        button.setOnClickListener(view -> action.run());
        parent.addView(button, new LinearLayout.LayoutParams(dp(72), -1));
    }

    private void bindCardGestures(FrameLayout row, MaterialCardView card, View actions) {
        int actionWidth = dp(216);
        float[] downX = new float[1];
        float[] downY = new float[1];
        float[] startTranslationX = new float[1];
        boolean[] longPressArmed = new boolean[1];
        boolean[] swiping = new boolean[1];

        Runnable startDrag = () -> {
            longPressArmed[0] = false;
            beginDrag(row);
        };

        card.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    downX[0] = event.getRawX();
                    downY[0] = event.getRawY();
                    startTranslationX[0] = view.getTranslationX();
                    swiping[0] = false;
                    longPressArmed[0] = bankSearch.getText().toString().trim().isEmpty();
                    if (longPressArmed[0]) handler.postDelayed(startDrag, DRAG_HOLD_MS);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - downX[0];
                    float dy = event.getRawY() - downY[0];
                    if (dragging && draggingRow == row) {
                        updateDrag(row, dy);
                        return true;
                    }

                    if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                        if (Math.abs(dx) > Math.abs(dy)) {
                            swiping[0] = true;
                            cancelLongPress(startDrag, longPressArmed);
                            float nextTranslation = Math.max(-actionWidth, Math.min(0, startTranslationX[0] + dx));
                            view.setTranslationX(nextTranslation);
                            actions.setVisibility(nextTranslation < 0 ? View.VISIBLE : View.INVISIBLE);
                            return true;
                        }
                        if (Math.abs(dy) > touchSlop) {
                            cancelLongPress(startDrag, longPressArmed);
                        }
                    }

                    if (swiping[0]) {
                        float nextTranslation = Math.max(-actionWidth, Math.min(0, startTranslationX[0] + dx));
                        view.setTranslationX(nextTranslation);
                        actions.setVisibility(nextTranslation < 0 ? View.VISIBLE : View.INVISIBLE);
                        return true;
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    cancelLongPress(startDrag, longPressArmed);
                    if (dragging && draggingRow == row) {
                        finishDrag(row);
                        return true;
                    }
                    if (swiping[0] || view.getTranslationX() != 0f) {
                        boolean reveal = view.getTranslationX() < -actionWidth / 2f;
                        if (reveal) actions.setVisibility(View.VISIBLE);
                        view.animate().translationX(reveal ? -actionWidth : 0).setDuration(140)
                                .withEndAction(() -> {
                                    if (!reveal) actions.setVisibility(View.INVISIBLE);
                                }).start();
                        return true;
                    }
                    if (event.getActionMasked() == MotionEvent.ACTION_UP
                            && Math.abs(event.getRawX() - downX[0]) < touchSlop
                            && Math.abs(event.getRawY() - downY[0]) < touchSlop) {
                        card.performClick();
                    }
                    return true;
                default:
                    return true;
            }
        });
    }

    private void cancelLongPress(Runnable runnable, boolean[] longPressArmed) {
        if (!longPressArmed[0]) {
            return;
        }
        longPressArmed[0] = false;
        handler.removeCallbacks(runnable);
    }

    private void beginDrag(View row) {
        if (!(row.getParent() instanceof LinearLayout)) return;
        LinearLayout section = (LinearLayout) row.getParent();
        if (section.getChildCount() < 2) return;
        dragging = true;
        draggingRow = row;
        dragFromIndex = section.indexOfChild(row);
        dragTargetIndex = dragFromIndex;
        dragStartRawY = 0f;
        dragStartElevation = row.getElevation();
        row.setPressed(true);
        row.setElevation(dp(12));
        row.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        row.animate().scaleX(1.02f).scaleY(1.02f).alpha(0.94f).setDuration(120).start();
        if (scrollView != null) {
            scrollView.requestDisallowInterceptTouchEvent(true);
        }
    }

    private void updateDrag(View row, float dy) {
        if (dragStartRawY == 0f) {
            dragStartRawY = dy;
        }
        row.setTranslationY(dy - dragStartRawY);
        int newTargetIndex = findDropIndex(row);
        if (newTargetIndex != dragTargetIndex) {
            dragTargetIndex = newTargetIndex;
            applyDragOffsets(row);
        }
    }

    private void finishDrag(View row) {
        int fromIndex = dragFromIndex;
        int toIndex = dragTargetIndex;
        dragging = false;
        draggingRow = null;
        dragFromIndex = -1;
        dragTargetIndex = -1;
        row.setPressed(false);
        row.setElevation(dragStartElevation);
        row.setLayerType(View.LAYER_TYPE_NONE, null);

        if (fromIndex >= 0 && toIndex >= 0 && fromIndex != toIndex) {
            LinearLayout section = (LinearLayout) row.getParent();
            List<QuestionRepository.QuestionBank> banks = new ArrayList<>();
            for (int i = 0; i < section.getChildCount(); i++) {
                banks.add((QuestionRepository.QuestionBank) section.getChildAt(i).getTag());
            }
            QuestionBankGroups.reorderWithin(currentBanks, banks, fromIndex, toIndex);
            saveCurrentOrder();
        }

        clearDragOffsets(row);
        row.animate()
                .translationY(0)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(160)
                .withEndAction(this::renderCards)
                .start();
        if (scrollView != null) {
            scrollView.requestDisallowInterceptTouchEvent(false);
        }
    }

    private void applyDragOffsets(View row) {
        int fromIndex = dragFromIndex;
        int targetIndex = dragTargetIndex;
        if (fromIndex < 0 || targetIndex < 0) {
            return;
        }
        int shift = row.getHeight();
        LinearLayout section = (LinearLayout) row.getParent();
        for (int i = 0; i < section.getChildCount(); i++) {
            View child = section.getChildAt(i);
            if (child == row) {
                continue;
            }
            float offset = 0f;
            if (targetIndex > fromIndex && i > fromIndex && i <= targetIndex) {
                offset = -shift;
            } else if (targetIndex < fromIndex && i >= targetIndex && i < fromIndex) {
                offset = shift;
            }
            child.animate().translationY(offset).setDuration(110).start();
        }
    }

    private void clearDragOffsets(View row) {
        LinearLayout section = (LinearLayout) row.getParent();
        for (int i = 0; i < section.getChildCount(); i++) {
            View child = section.getChildAt(i);
            if (child == row) {
                continue;
            }
            child.animate().translationY(0f).setDuration(120).start();
        }
    }

    private int findDropIndex(View row) {
        float movingCenter = row.getTop() + row.getTranslationY() + row.getHeight() / 2f;
        LinearLayout section = (LinearLayout) row.getParent();
        int targetIndex = section.indexOfChild(row);
        for (int i = 0; i < section.getChildCount(); i++) {
            View child = section.getChildAt(i);
            if (child == row) {
                continue;
            }
            float childCenter = child.getTop() + child.getHeight() / 2f;
            if (movingCenter > childCenter) {
                targetIndex = i;
            } else if (movingCenter < childCenter && i < targetIndex) {
                targetIndex = i;
                break;
            }
        }
        return Math.max(0, Math.min(targetIndex, section.getChildCount() - 1));
    }

    private void saveCurrentOrder() {
        List<String> ids = new ArrayList<>();
        for (QuestionRepository.QuestionBank bank : currentBanks) {
            ids.add(bank.getId());
        }
        QuestionRepository.setQuestionBankOrder(this, ids);
    }

    private void selectBank(QuestionRepository.QuestionBank bank) {
        selectedQuestionBankId = bank.getId();
        persistSelectedQuestionBankId();
        hideKeyboard();
        renderBankList();
    }

    private void editBank(QuestionRepository.QuestionBank bank) {
        if (bank.isImported()) {
            openEditor(bank.getId());
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("复制内置题库")
                .setMessage("内置题库不能直接修改。是否复制为自定义副本后编辑？")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("复制并编辑", (dialog, which) -> {
                    try {
                        QuestionRepository.QuestionBank copy =
                                QuestionRepository.copyQuestionBankForEditing(this, bank.getId());
                        selectedQuestionBankId = copy.getId();
                        persistSelectedQuestionBankId();
                        openEditor(copy.getId());
                    } catch (Exception e) {
                        Toast.makeText(this, "复制题库失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }

    private void openEditor(String questionBankId) {
        Intent intent = new Intent(this, QuestionBankEditorActivity.class);
        intent.putExtra(QuizActivity.EXTRA_QUESTION_BANK, questionBankId);
        startActivity(intent);
    }

    private void openWeChatForImport() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.tencent.mm");
        if (launch != null) {
            try {
                startActivity(launch);
                Toast.makeText(this, "在微信打开题库文件，选择「用其他应用打开」→ AIQuizLite",
                        Toast.LENGTH_LONG).show();
                return;
            } catch (android.content.ActivityNotFoundException | SecurityException ignored) {
                // WeChat may be unavailable in this Android profile.
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("无法打开微信")
                .setMessage("安装微信后，在聊天里打开题库文件，选择「用其他应用打开」或「分享」，再选 AIQuizLite。")
                .setNeutralButton("查看教程", (dialog, which) ->
                        startActivity(new Intent(this, ImportGuideActivity.class)))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void openDownloadLibraryForImport() {
        Intent intent = new Intent(this, DownloadLibraryActivity.class);
        intent.putExtra(DownloadLibraryActivity.EXTRA_IMPORT_MODE, true);
        libraryImportLauncher.launch(intent);
    }

    private void handleLibraryImportResult(ActivityResult result) {
        if (result.getResultCode() != RESULT_OK || result.getData() == null) {
            return;
        }
        String importedBankId = result.getData().getStringExtra(
                DownloadLibraryActivity.EXTRA_IMPORTED_BANK_ID
        );
        if (importedBankId == null || importedBankId.trim().isEmpty()) {
            return;
        }
        selectedQuestionBankId = importedBankId;
        persistSelectedQuestionBankId();
        QuestionRepository.resetCache();
        renderCards();
    }

    private void startAutomaticExport(QuestionRepository.QuestionBank bank) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingPermissionBank = bank;
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        exportToDownloadLibrary(bank);
    }

    private void handleStoragePermissionResult(boolean granted) {
        QuestionRepository.QuestionBank bank = pendingPermissionBank;
        pendingPermissionBank = null;
        if (bank == null) {
            return;
        }
        if (granted) {
            exportToDownloadLibrary(bank);
        } else {
            Toast.makeText(
                    this,
                    "未获得存储权限，将使用系统“另存为”",
                    Toast.LENGTH_LONG
            ).show();
            exportWithSystemPicker(bank);
        }
    }

    private void exportToDownloadLibrary(QuestionRepository.QuestionBank bank) {
        if (packageOperationRunning) {
            Toast.makeText(this, "题库包正在处理中", Toast.LENGTH_SHORT).show();
            return;
        }
        packageOperationRunning = true;
        Toast.makeText(this, "正在生成题库包…", Toast.LENGTH_SHORT).show();
        packageExecutor.execute(() -> {
            QuestionBankPackageManager.ExportedPackage exported = null;
            try {
                exported = QuestionBankPackageManager.exportToCache(this, bank);
                DownloadArchiveStore.ArchiveRecord saved =
                        DownloadArchiveStore.saveExport(this, bank.getId(), exported);
                runOnUiThread(() -> {
                    packageOperationRunning = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    showExportComplete(saved);
                });
            } catch (Exception e) {
                showPackageError("导出失败", e);
            } finally {
                if (exported != null) {
                    //noinspection ResultOfMethodCallIgnored
                    exported.getFile().delete();
                }
            }
        });
    }

    private void exportWithSystemPicker(QuestionRepository.QuestionBank bank) {
        if (packageOperationRunning) {
            Toast.makeText(this, "题库包正在处理中", Toast.LENGTH_SHORT).show();
            return;
        }
        packageOperationRunning = true;
        Toast.makeText(this, "正在生成题库包…", Toast.LENGTH_SHORT).show();
        packageExecutor.execute(() -> {
            try {
                QuestionBankPackageManager.ExportedPackage exported =
                        QuestionBankPackageManager.exportToCache(this, bank);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        packageOperationRunning = false;
                        //noinspection ResultOfMethodCallIgnored
                        exported.getFile().delete();
                        return;
                    }
                    pendingExport = exported;
                    saveZipLauncher.launch(exported.getDisplayFileName());
                });
            } catch (Exception e) {
                showPackageError("导出失败", e);
            }
        });
    }

    private void showExportComplete(DownloadArchiveStore.ArchiveRecord saved) {
        new AlertDialog.Builder(this)
                .setTitle("已保存到下载库")
                .setMessage(saved.getDisplayName() + "\n\n保存位置：" + DownloadArchiveStore.DISPLAY_FOLDER)
                .setNegativeButton("完成", null)
                .setNeutralButton("分享", (dialog, which) -> shareArchive(saved))
                .setPositiveButton("查看下载库", (dialog, which) ->
                        startActivity(new Intent(this, DownloadLibraryActivity.class)))
                .show();
    }

    private void shareArchive(DownloadArchiveStore.ArchiveRecord record) {
        try {
            Uri uri = DownloadArchiveStore.shareUri(this, record);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/zip");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.putExtra(Intent.EXTRA_SUBJECT, record.getDisplayName());
            share.setClipData(ClipData.newUri(getContentResolver(), record.getDisplayName(), uri));
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "分享题库包"));
        } catch (Exception e) {
            showPackageError("无法打开分享页面", e);
        }
    }

    private void handleSaveDestination(Uri destination) {
        QuestionBankPackageManager.ExportedPackage exported = pendingExport;
        pendingExport = null;
        if (destination == null || exported == null) {
            packageOperationRunning = false;
            if (exported != null) {
                //noinspection ResultOfMethodCallIgnored
                exported.getFile().delete();
            }
            return;
        }
        packageExecutor.execute(() -> {
            try (InputStream input = new FileInputStream(exported.getFile());
                 OutputStream output = getContentResolver().openOutputStream(destination, "w")) {
                if (output == null) {
                    throw new IllegalStateException("无法写入所选位置");
                }
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
                output.flush();
                runOnUiThread(() -> {
                    packageOperationRunning = false;
                    //noinspection ResultOfMethodCallIgnored
                    exported.getFile().delete();
                    Toast.makeText(this, "题库包已保存", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                //noinspection ResultOfMethodCallIgnored
                exported.getFile().delete();
                showPackageError("保存失败", e);
            }
        });
    }

    private void showPackageError(String title, Exception error) {
        runOnUiThread(() -> {
            packageOperationRunning = false;
            if (isFinishing() || isDestroyed()) {
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(error.getMessage() == null ? "题库包处理失败" : error.getMessage())
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
        });
    }

    private void confirmDelete(QuestionRepository.QuestionBank bank) {
        new AlertDialog.Builder(this)
                .setTitle("删除题库")
                .setMessage("确认删除“" + bank.getDisplayName() + "”吗？")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("删除", (dialog, which) -> {
                    boolean deleted = QuestionRepository.deleteQuestionBank(this, bank.getId());
                    if (!deleted) {
                        Toast.makeText(this, "至少需要保留一个题库", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new ProgressStore(this).clearQuestionBankData(bank.getId());
                    if (bank.getId().equals(selectedQuestionBankId)) {
                        selectedQuestionBankId = QuestionRepository.getDefaultQuestionBank(this).getId();
                        persistSelectedQuestionBankId();
                    }
                    Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                    renderCards();
                })
                .show();
    }

    private void persistSelectedQuestionBankId() {
        getSharedPreferences(MainActivity.PREF_NAME, MODE_PRIVATE)
                .edit()
                .putString(MainActivity.KEY_SELECTED_BANK, selectedQuestionBankId)
                .apply();
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    @Override
    protected void onDestroy() {
        packageExecutor.shutdownNow();
        super.onDestroy();
    }
}
