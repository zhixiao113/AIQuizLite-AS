package com.example.aiquizlite;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

public class ExternalImportActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            route(getIntent());
        } catch (RuntimeException error) {
            Toast.makeText(this, "无法打开题库文件，请从微信重新分享", Toast.LENGTH_LONG).show();
        }
        finish();
    }

    private void route(Intent source) {
        String action = source.getAction();
        if (!Intent.ACTION_VIEW.equals(action) && !Intent.ACTION_SEND.equals(action)) return;
        Uri uri = findSharedUri(source);
        CharSequence sharedText = source.getCharSequenceExtra(Intent.EXTRA_TEXT);
        boolean readableShare = uri != null && "content".equals(uri.getScheme());
        boolean questionText = uri == null && ExternalImportRules.resolve(
                null, null, false, sharedText) == ExternalImportRules.Destination.QUESTION_BANK_JSON;
        if (!readableShare && !questionText) {
            Toast.makeText(this, "仅支持通过分享或其他应用打开 JSON / ZIP 题库", Toast.LENGTH_LONG).show();
            return;
        }

        Intent target = new Intent(this, ImportQuestionBankActivity.class).setAction(action);
        if (readableShare) {
            // Forward one read grant; don't query a third-party provider on the UI thread.
            target.setDataAndType(uri, source.getType());
            target.setClipData(ClipData.newRawUri("题库文件", uri));
            target.addFlags(source.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            target.putExtra(Intent.EXTRA_TEXT, sharedText.toString());
        }
        startActivity(target);
    }

    static Uri findSharedUri(Intent intent) {
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            return intent.getData();
        }
        Object stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (stream instanceof Uri) return (Uri) stream;
        ClipData clipData = intent.getClipData();
        if (clipData != null && clipData.getItemCount() > 0) {
            Uri uri = clipData.getItemAt(0).getUri();
            if (uri != null) return uri;
        }
        return intent.getData();
    }
}
