package com.example.contactsharingapp;

import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.*;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import java.io.*;

public class MainActivity extends AppCompatActivity {

    private TextView tvIncoming;
    private ImageView ivIncomingImage;
    private EditText etShareText;
    private Button btnShareText, btnPickImage, btnSharePickedImage, btnPickFile, btnSharePickedFile;

    private Uri pickedImageUri;
    private Uri pickedFileUri;

    // ActivityResultLaunchers
    private ActivityResultLauncher<String> pickImageLauncher;
    private ActivityResultLauncher<String[]> pickFileLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Views
        tvIncoming = findViewById(R.id.tvIncoming);
        ivIncomingImage = findViewById(R.id.ivIncomingImage);
        etShareText = findViewById(R.id.etShareText);
        btnShareText = findViewById(R.id.btnShareText);
        btnPickImage = findViewById(R.id.btnPickImage);
        btnSharePickedImage = findViewById(R.id.btnSharePickedImage);
        btnPickFile = findViewById(R.id.btnPickFile);
        btnSharePickedFile = findViewById(R.id.btnSharePickedFile);

        handleIncomingIntent(getIntent());

        // Launchers
        pickImageLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(),
                new ActivityResultCallback<Uri>() {
                    @Override
                    public void onActivityResult(Uri uri) {
                        if (uri != null) {
                            pickedImageUri = uri;
                            ivIncomingImage.setImageURI(uri);
                            ivIncomingImage.setVisibility(View.VISIBLE);
                            btnSharePickedImage.setEnabled(true);
                            tvIncoming.setText("Picked image: " + getFileName(uri));
                        }
                    }
                });

        pickFileLauncher = registerForActivityResult(new ActivityResultContracts.OpenDocument(),
                new ActivityResultCallback<Uri>() {
                    @Override
                    public void onActivityResult(Uri uri) {
                        if (uri != null) {
                            // persist permission to read later
                            getContentResolver().takePersistableUriPermission(uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            pickedFileUri = uri;
                            btnSharePickedFile.setEnabled(true);
                            tvIncoming.setText("Picked file: " + getFileName(uri));
                        }
                    }
                });

        // Button actions
        btnShareText.setOnClickListener(v -> shareText());
        btnPickImage.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        btnSharePickedImage.setOnClickListener(v -> {
            if (pickedImageUri != null) shareImageUri(pickedImageUri);
        });

        btnPickFile.setOnClickListener(v -> {
            // allow any type; user can filter via MIME if desired
            pickFileLauncher.launch(new String[] {"*/*"});
        });

        btnSharePickedFile.setOnClickListener(v -> {
            if (pickedFileUri != null) shareFileUri(pickedFileUri);
        });
    }

    // Handle other apps sharing to us
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;

        String action = intent.getAction();
        String type = intent.getType();

        if (Intent.ACTION_SEND.equals(action) && type != null) {
            if ("text/plain".equals(type)) {
                String sharedText = intent.getStringExtra(Intent.EXTRA_TEXT);
                tvIncoming.setText("Received text: " + (sharedText != null ? sharedText : ""));
                ivIncomingImage.setVisibility(View.GONE);
            } else if (type.startsWith("image/")) {
                Uri imageUri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (imageUri != null) {
                    ivIncomingImage.setImageURI(imageUri);
                    ivIncomingImage.setVisibility(View.VISIBLE);
                    tvIncoming.setText("Received image");
                }
            }
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action) && type != null && type.startsWith("image/")) {
            tvIncoming.setText("Received multiple images");
            ivIncomingImage.setVisibility(View.GONE);
        }
    }

    private void shareText() {
        String text = etShareText.getText().toString().trim();
        if (text.isEmpty()) {
            Toast.makeText(this, "Enter text to share", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent send = new Intent();
        send.setAction(Intent.ACTION_SEND);
        send.putExtra(Intent.EXTRA_TEXT, text);
        send.setType("text/plain");
        startActivity(Intent.createChooser(send, "Share text via"));
    }

    // Share an image available as a content URI
    private void shareImageUri(Uri uri) {
        if (uri == null) return;

        Intent share = new Intent();
        share.setAction(Intent.ACTION_SEND);
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.setType(getMimeType(uri, "image/*"));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Share image via"));
    }

    // Share generic file: ensure we expose a content uri via FileProvider if needed.
    // If the URI is a content:// from provider, we can re-share it with grant permission.
    private void shareFileUri(Uri uri) {
        if (uri == null) return;

        String mime = getMimeType(uri, "*/*");

        Intent share = new Intent();
        share.setAction(Intent.ACTION_SEND);
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.setType(mime);
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Share file via"));
    }

    // Helper: get file display name from a content Uri
    private String getFileName(Uri uri) {
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) result = cursor.getString(idx);
                }
            } catch (Exception ignored) {}
        }
        if (result == null) {
            result = uri.getLastPathSegment();
        }
        return result;
    }

    // Helper: get mime type of a content Uri
    private String getMimeType(Uri uri, String fallback) {
        ContentResolver cr = getContentResolver();
        String type = cr.getType(uri);
        if (type == null) {
            String ext = MimeTypeMap.getFileExtensionFromUrl(uri.toString());
            if (ext != null) {
                type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            }
        }
        return type != null ? type : fallback;
    }
}
