package com.dsh.launcher;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final String TARGET = "http://127.0.0.1:8090";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri uri = Uri.parse(TARGET);

        Intent chrome = new Intent(Intent.ACTION_VIEW, uri);
        chrome.setPackage("com.android.chrome");
        chrome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        try {
            startActivity(chrome);
        } catch (Exception e) {
            Intent any = new Intent(Intent.ACTION_VIEW, uri);
            any.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(any);
            } catch (Exception ex) {
                Toast.makeText(this, "未找到可用浏览器打开 " + TARGET, Toast.LENGTH_LONG).show();
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
