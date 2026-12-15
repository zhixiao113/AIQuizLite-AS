package com.example.aiquizlite;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import java.util.ArrayList;
import java.util.List;

public class ImportDestinationDialog extends DialogFragment {
    static final String TAG = "question_bank_import_destination";
    private static final int UNGROUPED = 0;
    private static final int CREATE_GROUP = 1;
    private int selected;
    private EditText groupName;

    static ImportDestinationDialog create(String name, int count) {
        ImportDestinationDialog fragment = new ImportDestinationDialog();
        Bundle arguments = new Bundle();
        arguments.putString("name", name);
        arguments.putInt("count", count);
        fragment.setArguments(arguments);
        return fragment;
    }

    @Override
    public Dialog onCreateDialog(Bundle state) {
        List<QuestionBankGroups.Group> groups = QuestionBankImportDestination
                .loadGroups(requireContext()).all();
        List<String> labels = new ArrayList<>();
        labels.add("不分组");
        labels.add("新建分组");
        for (QuestionBankGroups.Group group : groups) {
            labels.add("分到「" + group.name + "」");
        }
        if (state != null) {
            selected = state.getInt("selected", UNGROUPED) == CREATE_GROUP ? CREATE_GROUP : UNGROUPED;
            String selectedId = state.getString("selected_group");
            for (int i = 0; i < groups.size(); i++) {
                if (groups.get(i).id.equals(selectedId)) selected = i + 2;
            }
        }
        groupName = new EditText(requireContext());
        groupName.setHint("分组名称");
        groupName.setSingleLine(true);
        if (state != null) groupName.setText(state.getString("new_name", ""));
        FrameLayout field = new FrameLayout(requireContext());
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        field.setPadding(padding, 0, padding, 0);
        android.widget.LinearLayout footer = new android.widget.LinearLayout(requireContext());
        footer.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.TextView summary = new android.widget.TextView(requireContext());
        summary.setText(requireArguments().getString("name") + " · " + requireArguments().getInt("count") + " 道题");
        summary.setMaxLines(2);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        footer.addView(summary);
        footer.addView(groupName, new android.widget.LinearLayout.LayoutParams(-1, -2));
        field.addView(footer, new FrameLayout.LayoutParams(-1, -2));
        groupName.setVisibility(selected == CREATE_GROUP ? View.VISIBLE : View.GONE);
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle("选择导入分组")
                .setSingleChoiceItems(labels.toArray(new String[0]), selected, (ignored, option) -> {
                    selected = option;
                    groupName.setVisibility(option == CREATE_GROUP ? View.VISIBLE : View.GONE);
                    if (option != CREATE_GROUP) {
                        ((android.view.inputmethod.InputMethodManager) requireContext()
                                .getSystemService(android.content.Context.INPUT_METHOD_SERVICE))
                                .hideSoftInputFromWindow(groupName.getWindowToken(), 0);
                        groupName.clearFocus();
                    }
                })
                .setView(field)
                .setNegativeButton(android.R.string.cancel, (ignored, which) -> cancelImport())
                .setPositiveButton("确认导入", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    String groupId = selected < 2 ? null : groups.get(selected - 2).id;
                    String newName = selected == CREATE_GROUP ? groupName.getText().toString() : null;
                    QuestionBankImportDestination destination = new QuestionBankImportDestination(groupId, newName);
                    try {
                        destination.validate(requireContext());
                    } catch (IllegalArgumentException error) {
                        if (newName != null) groupName.setError(error.getMessage());
                        else android.widget.Toast.makeText(requireContext(), error.getMessage(),
                                android.widget.Toast.LENGTH_LONG).show();
                        return;
                    }
                    ((ImportQuestionBankActivity) requireActivity()).confirmDestination(destination);
                    dismiss();
                }));
        visibleGroups = groups;
        return dialog;
    }

    private List<QuestionBankGroups.Group> visibleGroups;

    @Override
    public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("selected", selected);
        if (selected >= 2 && visibleGroups != null) {
            state.putString("selected_group", visibleGroups.get(selected - 2).id);
        }
        if (groupName != null) state.putString("new_name", groupName.getText().toString());
    }

    @Override
    public void onCancel(DialogInterface dialog) {
        super.onCancel(dialog);
        cancelImport();
    }

    private void cancelImport() {
        ((ImportQuestionBankActivity) requireActivity()).cancelDestination();
    }
}
