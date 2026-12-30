package com.example.offgridmessenger.ui;

import com.example.offgridmessenger.util.AiSmartReplyEngine;
import com.example.offgridmessenger.util.Session;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.adapter.MessageAdapter;
import com.example.offgridmessenger.databinding.ActivityChatBinding;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.MessageEntity;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.model.ChatMessage;
import com.example.offgridmessenger.model.MessageStatus;
import com.example.offgridmessenger.util.NotificationHelper;
import com.example.offgridmessenger.util.AvatarStore;
import com.example.offgridmessenger.util.UiUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ChatActivity extends AppCompatActivity implements MeshManager.MeshListener, MessageAdapter.OnMessageActionListener {
    private static final int REQUEST_PICK_IMAGE = 2001;

    ActivityChatBinding b;
    ArrayList<ChatMessage> messages = new ArrayList<>();
    MessageAdapter adapter;
    /** Who this chat is with: the peer's unique ID. peerName is only the label shown at the top. */
    private String peerId = "";
    private String peerName = "Peer";

    private ChatMessage replyingToMessage = null;
    private MediaRecorder mediaRecorder = null;
    private String audioFilePath = null;
    private boolean isRecordingAudio = false;
    private boolean isAudioPaused = false;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable typingTimeout = () -> updateConnectionUI();
    private long lastTypingSentAt = 0L;

    private static final String[] DEMO_MESH_REPLIES = {
        "Received over OffGrid Mesh! Signal: -52 dBm (Direct P2P Link) 📡",
        "Got it! Message routed through local P2P Mesh node 👍",
        "Payload acknowledged by peer node. Local integrity verified ✔",
        "Awesome! Zero internet or cellular data used for this message.",
        "Offline mesh transmission successful! Ready for next packet."
    };
    private int replyIndex = 0;

    @Override
    public void onCreate(Bundle s) {
        super.onCreate(s);
        try {
            UiUtils.enableFullScreen(this);
            b = ActivityChatBinding.inflate(getLayoutInflater());
            setContentView(b.getRoot());

            ViewCompat.setOnApplyWindowInsetsListener(b.getRoot(), (v, insets) -> {
                Insets imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime());
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                int bottomPadding = Math.max(imeInsets.bottom, systemBars.bottom);
                v.setPadding(0, 0, 0, bottomPadding);

                if (imeInsets.bottom > 0 && messages != null && !messages.isEmpty()) {
                    b.messagesList.postDelayed(() -> {
                        if (b != null) {
                            b.messagesList.scrollToPosition(messages.size() - 1);
                        }
                    }, 50);
                }
                return WindowInsetsCompat.CONSUMED;
            });

            String target = getIntent().getStringExtra("EXTRA_PEER_NAME");
            if (target != null && !target.trim().isEmpty()) {
                peerName = target.trim();
            }
            String targetId = getIntent().getStringExtra("EXTRA_PEER_ID");
            // Chats saved before IDs existed live under "legacy:<name>"; see AppDatabase.MIGRATION_5_6.
            peerId = (targetId != null && !targetId.trim().isEmpty())
                    ? targetId.trim()
                    : "legacy:" + peerName.toLowerCase();

            b.peerName.setText(peerName);
            if (!peerName.isEmpty()) {
                b.peerAvatar.setText(peerName.substring(0, 1).toUpperCase());
            } else {
                b.peerAvatar.setText("P");
            }
            AvatarStore.apply(b.peerAvatar, peerId); // the peer's photo, if they sent one
            b.backButton.setOnClickListener(v -> finish());

            loadMessagesFromDatabase();

            adapter = new MessageAdapter(messages, this);
            LinearLayoutManager lm = new LinearLayoutManager(this);
            b.messagesList.setLayoutManager(lm);
            b.messagesList.setAdapter(adapter);

            ItemTouchHelper.SimpleCallback swipeToReplyCallback = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.RIGHT | ItemTouchHelper.LEFT) {
                @Override
                public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                    return false;
                }

                @Override
                public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder viewHolder) {
                    return 0.15f; // Short swipe distance triggers reply
                }

                @Override
                public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView recyclerView,
                                        @NonNull RecyclerView.ViewHolder viewHolder,
                                        float dX, float dY, int actionState, boolean isCurrentlyActive) {
                    float maxSwipePx = 120f; // Max slide distance = ~60dp
                    float clampedDx = Math.max(-maxSwipePx, Math.min(maxSwipePx, dX));
                    super.onChildDraw(c, recyclerView, viewHolder, clampedDx, dY, actionState, isCurrentlyActive);
                }

                @Override
                public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                    int position = viewHolder.getBindingAdapterPosition();
                    if (position != RecyclerView.NO_POSITION && position < messages.size()) {
                        ChatMessage msg = messages.get(position);
                        onReplyRequested(msg);
                    }
                    if (adapter != null) {
                        adapter.notifyItemChanged(position);
                    }
                }
            };
            new ItemTouchHelper(swipeToReplyCallback).attachToRecyclerView(b.messagesList);

            if (!messages.isEmpty()) {
                b.messagesList.scrollToPosition(messages.size() - 1);
            }

            b.messagesList.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (bottom < oldBottom && messages != null && !messages.isEmpty()) {
                    b.messagesList.postDelayed(() -> {
                        if (b != null) {
                            b.messagesList.scrollToPosition(messages.size() - 1);
                        }
                    }, 100);
                }
            });

            b.sendButton.setOnClickListener(v -> {
                if (isRecordingAudio) {
                    stopAudioRecordingAndSend();
                } else {
                    sendMessage();
                }
            });

            b.attachButton.setOnClickListener(v -> pickImageFromGallery());

            b.micButton.setOnClickListener(v -> toggleAudioRecording());

            b.cancelReplyButton.setOnClickListener(v -> clearReplyPreview());

            // Tell the peer we are typing (throttled), like WhatsApp's "typing..." indicator
            b.messageInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
                @Override public void onTextChanged(CharSequence s, int st, int bf, int c) {}
                @Override public void afterTextChanged(Editable s) {
                    if (s == null || s.length() == 0) return;
                    long now = System.currentTimeMillis();
                    if (now - lastTypingSentAt < 2500) return;
                    lastTypingSentAt = now;
                    MeshManager mm = MeshManager.getInstance(ChatActivity.this);
                    mm.sendTyping(peerId);
                }
            });

            b.menuButton.setOnClickListener(v -> {
                PopupMenu popup = new PopupMenu(this, v);
                popup.getMenuInflater().inflate(R.menu.chat_popup_menu, popup.getMenu());
                popup.setOnMenuItemClickListener(item -> {
                    if (item.getItemId() == R.id.action_clear_chat) {
                        new AlertDialog.Builder(this)
                            .setTitle("Clear chat")
                            .setMessage("Delete all messages with " + peerName + " from this device?")
                            .setPositiveButton("Clear", (d, w) -> {
                                try {
                                    AppDatabase.getInstance(this).messageDao().deleteConversation(getCurrentAccountUser(), peerId);
                                } catch (Exception e) {
                                    e.printStackTrace();
                                }
                                messages.clear();
                                if (adapter != null) adapter.notifyDataSetChanged();
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                        return true;
                    } else if (item.getItemId() == R.id.action_view_profile) {
                        boolean connected = MeshManager.getInstance(this).isPeerConnected(peerId);
                        new AlertDialog.Builder(this)
                            .setTitle(peerName)
                            .setMessage((connected ? "Status: online (connected)" : "Status: " + lastSeenText())
                                + "\nID: " + shortPeerId()
                                + "\nMessages in this chat: " + messages.size())
                            .setPositiveButton("OK", null)
                            .show();
                        return true;
                    }
                    return false;
                });
                popup.show();
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** Enough of the ID to tell apart two people who use the same name. */
    private String shortPeerId() {
        return peerId.startsWith("legacy:") ? "none (saved before IDs existed)" : peerId.substring(0, Math.min(8, peerId.length()));
    }

    private String getCurrentAccountUser() {
        SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
        return Session.username(this, "default").toLowerCase().trim();
    }

    private Bitmap scaleBitmapDown(Bitmap bitmap, int maxDimension) {
        if (bitmap == null) return null;
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width <= maxDimension && height <= maxDimension) return bitmap;

        float ratio = Math.min((float) maxDimension / width, (float) maxDimension / height);
        int newWidth = Math.round(width * ratio);
        int newHeight = Math.round(height * ratio);
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true);
    }

    private void pickImageFromGallery() {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            startActivityForResult(Intent.createChooser(intent, "Select Photo"), REQUEST_PICK_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "Error opening gallery", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                Uri imageUri = data.getData();
                // Read only the size first, then decode a down-sampled copy: a full camera photo can run out of memory.
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(imageUri)) {
                    BitmapFactory.decodeStream(in, null, bounds);
                }
                int sample = 1;
                while (bounds.outWidth / (sample * 2) >= 720 && bounds.outHeight / (sample * 2) >= 720) sample *= 2;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                Bitmap bitmap;
                try (InputStream in = getContentResolver().openInputStream(imageUri)) {
                    bitmap = BitmapFactory.decodeStream(in, null, opts);
                }
                if (bitmap != null) {
                    Bitmap scaledBitmap = scaleBitmapDown(bitmap, 720);
                    ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                    scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 65, outputStream);
                    byte[] bytes = outputStream.toByteArray();
                    String base64Image = Base64.encodeToString(bytes, Base64.NO_WRAP);

                    sendMediaMessage("📷 Photo", base64Image, "image");
                }
            } catch (Exception e) {
                Toast.makeText(this, "Error processing image", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void toggleAudioRecording() {
        if (!isRecordingAudio) {
            startAudioRecording();
        } else if (!isAudioPaused) {
            pauseAudioRecording();
        } else {
            resumeAudioRecording();
        }
    }

    private void startAudioRecording() {
        try {
            audioFilePath = getCacheDir().getAbsolutePath() + "/audio_" + System.currentTimeMillis() + ".m4a";
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mediaRecorder = new MediaRecorder(this);
            } else {
                mediaRecorder = new MediaRecorder();
            }
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setOutputFile(audioFilePath);
            mediaRecorder.prepare();
            mediaRecorder.start();

            isRecordingAudio = true;
            isAudioPaused = false;
            b.micButton.setText("⏸️");
            Toast.makeText(this, "Recording Voice Note... Tap ⏸️ to pause or ➤ to send.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Microphone permission or hardware required", Toast.LENGTH_SHORT).show();
            isRecordingAudio = false;
            isAudioPaused = false;
        }
    }

    private void pauseAudioRecording() {
        try {
            if (mediaRecorder != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                mediaRecorder.pause();
                isAudioPaused = true;
                b.micButton.setText("▶️");
                Toast.makeText(this, "Recording paused. Tap ▶️ to resume or ➤ to send.", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void resumeAudioRecording() {
        try {
            if (mediaRecorder != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                mediaRecorder.resume();
                isAudioPaused = false;
                b.micButton.setText("⏸️");
                Toast.makeText(this, "Recording resumed...", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void stopAudioRecordingAndSend() {
        try {
            if (mediaRecorder != null) {
                if (isAudioPaused && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    mediaRecorder.resume();
                }
                mediaRecorder.stop();
                mediaRecorder.release();
                mediaRecorder = null;
            }
            isRecordingAudio = false;
            isAudioPaused = false;
            b.micButton.setText("🎙️");

            if (audioFilePath != null && new File(audioFilePath).exists()) {
                File file = new File(audioFilePath);
                byte[] bytes = new byte[(int) file.length()];
                FileInputStream fis = new FileInputStream(file);
                int readBytes = fis.read(bytes);
                fis.close();
                if (readBytes > 0) {
                    String base64Audio = Base64.encodeToString(bytes, Base64.NO_WRAP);
                    sendMediaMessage("🎙️ Voice Note", base64Audio, "audio");
                }
            }
        } catch (Exception e) {
            isRecordingAudio = false;
            isAudioPaused = false;
            b.micButton.setText("🎙️");
        }
    }

    private void sendMediaMessage(String textCaption, String mediaData, String mediaType) {
        if (!MeshManager.mediaFits(mediaData)) {
            Toast.makeText(this, "File is too large to send", Toast.LENGTH_SHORT).show();
            return;
        }
        long now = System.currentTimeMillis();
        SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
        boolean isDemoMode = prefs.getBoolean("demo_mode", false);

        MeshManager meshManager = MeshManager.getInstance(this);
        String currentAccount = getCurrentAccountUser();
        String msgId = MeshManager.newMessageId();

        String rSender = replyingToMessage != null ? (replyingToMessage.sent ? "You" : peerName) : null;
        String rText = replyingToMessage != null ? replyingToMessage.text : null;
        String rSenderId = replyingToMessage != null
                ? (replyingToMessage.sent ? meshManager.getLocalUserId() : peerId) : null;

        // Only counts as sent if it really went out over a live connection to this exact peer.
        boolean delivered = isDemoMode || meshManager.sendChat(peerId, msgId, mediaType, textCaption, mediaData, rSenderId, rText);
        boolean pending = !delivered;

        try {
            AppDatabase.getInstance(this).messageDao().insertMessage(
                new MessageEntity(currentAccount, peerName, textCaption, true, now, pending, false, mediaData, mediaType, null, rSender, rText)
                    .withIds(peerId, msgId)
            );
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (delivered) {
            Toast.makeText(this, "Media sent successfully", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Peer is offline. Media queued for auto-delivery.", Toast.LENGTH_SHORT).show();
        }

        ChatMessage chatMsg = new ChatMessage(0, textCaption, true, formatTime(now), pending, mediaData, mediaType, null, rSender, rText);
        chatMsg.timestamp = now;
        chatMsg.msgId = msgId;
        chatMsg.progressPercent = 15;
        messages.add(chatMsg);
        int newPos = messages.size() - 1;
        adapter.notifyItemInserted(newPos);
        b.messagesList.scrollToPosition(newPos);
        clearReplyPreview();

        Handler progressHandler = new Handler(Looper.getMainLooper());
        progressHandler.postDelayed(() -> {
            chatMsg.progressPercent = 45;
            if (adapter != null) adapter.notifyItemChanged(newPos);
        }, 250);
        progressHandler.postDelayed(() -> {
            chatMsg.progressPercent = 80;
            if (adapter != null) adapter.notifyItemChanged(newPos);
        }, 550);
        progressHandler.postDelayed(() -> {
            chatMsg.progressPercent = 100;
            if (adapter != null) adapter.notifyItemChanged(newPos);
        }, 850);
    }

    private void sendMessage() {
        if (b == null) return;
        String t = b.messageInput.getText().toString().trim();
        if (t.isEmpty()) return;

        long now = System.currentTimeMillis();
        SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
        boolean isDemoMode = prefs.getBoolean("demo_mode", false);

        MeshManager meshManager = MeshManager.getInstance(this);
        String currentAccount = getCurrentAccountUser();
        String msgId = MeshManager.newMessageId();

        String rSender = replyingToMessage != null ? (replyingToMessage.sent ? "You" : peerName) : null;
        String rText = replyingToMessage != null ? replyingToMessage.text : null;
        String rSenderId = replyingToMessage != null
                ? (replyingToMessage.sent ? meshManager.getLocalUserId() : peerId) : null;

        // Only counts as sent if it really went out over a live connection to this exact peer.
        boolean delivered = isDemoMode || meshManager.sendChat(peerId, msgId, "text", t, null, rSenderId, rText);
        boolean pending = !delivered;

        try {
            AppDatabase.getInstance(this).messageDao().insertMessage(
                new MessageEntity(currentAccount, peerName, t, true, now, pending, false, null, "text", null, rSender, rText)
                    .withIds(peerId, msgId)
            );
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (!delivered) {
            Toast.makeText(this, "Peer is offline. Message queued for auto-delivery.", Toast.LENGTH_SHORT).show();
        }

        ChatMessage sentMsg = new ChatMessage(0, t, true, formatTime(now), pending, null, "text", null, rSender, rText);
        sentMsg.timestamp = now;
        sentMsg.msgId = msgId;
        messages.add(sentMsg);
        int newPos = messages.size() - 1;
        adapter.notifyItemInserted(newPos);
        b.messagesList.scrollToPosition(newPos);
        b.messageInput.setText("");
        clearReplyPreview();

        if (isDemoMode) {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    String reply = DEMO_MESH_REPLIES[replyIndex % DEMO_MESH_REPLIES.length];
                    replyIndex++;

                    long replyTime = System.currentTimeMillis();
                    try {
                        AppDatabase.getInstance(this).messageDao().insertMessage(
                            new MessageEntity(currentAccount, peerName, reply, false, replyTime, false, false, null, "text", null, null, null)
                                .withIds(peerId, MeshManager.newMessageId())
                        );
                    } catch (Exception e) {
                        e.printStackTrace();
                    }

                    try {
                        AppDatabase.getInstance(this).messageDao().raiseStatusByMsgId(currentAccount, peerId, msgId, MessageStatus.READ);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                    sentMsg.status = MessageStatus.READ;
                    int sentPos = messages.indexOf(sentMsg);
                    if (sentPos >= 0) adapter.notifyItemChanged(sentPos);

                    ChatMessage demoMsg = new ChatMessage(0, reply, false, formatTime(replyTime), false, null, "text", null, null, null);
                    demoMsg.timestamp = replyTime;
                    messages.add(demoMsg);
                    int pos = messages.size() - 1;
                    adapter.notifyItemInserted(pos);
                    if (b != null) {
                        b.messagesList.scrollToPosition(pos);
                    }
                }
            }, 1200);
        }
    }

    private void clearReplyPreview() {
        replyingToMessage = null;
        if (b != null) {
            b.replyPreviewLayout.setVisibility(View.GONE);
        }
    }

    @Override
    public void onReplyRequested(ChatMessage message) {
        replyingToMessage = message;
        if (b != null && message != null) {
            b.replyPreviewLayout.setVisibility(View.VISIBLE);
            b.replyPreviewSender.setText("Replying to " + (message.sent ? "You" : peerName));
            b.replyPreviewText.setText(message.text != null ? message.text : "");
        }
    }

    @Override
    public void onQuotedReplyClicked(ChatMessage message) {
        if (message == null || message.replyText == null || message.replyText.trim().isEmpty()) return;
        int targetPos = -1;
        String cleanReplyText = message.replyText.trim();
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage item = messages.get(i);
            if (item != null && item.text != null && item.text.trim().equalsIgnoreCase(cleanReplyText)) {
                targetPos = i;
                break;
            }
        }
        if (targetPos != -1) {
            final int pos = targetPos;
            b.messagesList.smoothScrollToPosition(pos);
            b.messagesList.postDelayed(() -> {
                RecyclerView.ViewHolder vh = b.messagesList.findViewHolderForAdapterPosition(pos);
                if (vh != null && vh.itemView != null) {
                    View bubble = vh.itemView.findViewById(R.id.messageBubble);
                    if (bubble != null) {
                        bubble.animate().scaleX(1.08f).scaleY(1.08f).setDuration(180).withEndAction(() -> {
                            bubble.animate().scaleX(1.0f).scaleY(1.0f).setDuration(180).start();
                        }).start();
                    }
                }
            }, 250);
        }
    }

    @Override
    public void onReactionSelected(ChatMessage message, String emoji) {
        if (message == null || emoji == null) return;
        message.reaction = emoji;
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        if (message.id > 0) {
            try {
                AppDatabase.getInstance(this).messageDao().updateReaction(message.id, emoji);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        if (message.msgId != null) {
            MeshManager.getInstance(this).sendReaction(peerId, message.msgId, emoji);
        }
    }

    @Override
    public void onDeleteRequested(ChatMessage message) {
        if (message == null) return;
        try {
            if (message.id > 0) {
                AppDatabase.getInstance(this).messageDao().deleteMessageById(message.id);
            } else if (message.msgId != null) {
                AppDatabase.getInstance(this).messageDao().deleteByMsgId(getCurrentAccountUser(), peerId, message.msgId);
            }

            messages.remove(message);
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }

            if (message.msgId != null) {
                MeshManager.getInstance(this).sendDelete(peerId, message.msgId);
            }

            Toast.makeText(this, "Message deleted", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String formatTime(long timestamp) {
        if (timestamp <= 0) return "Now";
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("h:mm a", Locale.getDefault());
            return sdf.format(new Date(timestamp));
        } catch (Exception e) {
            return "Now";
        }
    }

    private void loadMessagesFromDatabase() {
        try {
            SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
            boolean isDemoMode = prefs.getBoolean("demo_mode", false);
            String currentAccount = getCurrentAccountUser();

            NotificationHelper.clearNotificationForPeer(this, peerId);
            if (!isDemoMode) MeshManager.getInstance(this).sendReadReceipts(peerId);

            List<MessageEntity> dbMessages = AppDatabase.getInstance(this).messageDao().getMessagesForPeer(currentAccount, peerId);
            if (dbMessages == null) {
                dbMessages = new ArrayList<>();
            }

            if (dbMessages.isEmpty() && isDemoMode) {
                long now = System.currentTimeMillis();
                AppDatabase.getInstance(this).messageDao().insertMessage(new MessageEntity(currentAccount, peerName, "Hey! Are you nearby?", false, now - 3000, false, false, null, "text", null, null, null).withIds(peerId, MeshManager.newMessageId()));
                AppDatabase.getInstance(this).messageDao().insertMessage(new MessageEntity(currentAccount, peerName, "Yes, I'm here.", true, now - 2000, false, false, null, "text", null, null, null).withIds(peerId, MeshManager.newMessageId()));
                AppDatabase.getInstance(this).messageDao().insertMessage(new MessageEntity(currentAccount, peerName, "Great, let me test the mesh connection.", false, now - 1000, false, false, null, "text", null, null, null).withIds(peerId, MeshManager.newMessageId()));
                dbMessages = AppDatabase.getInstance(this).messageDao().getMessagesForPeer(currentAccount, peerId);
                if (dbMessages == null) {
                    dbMessages = new ArrayList<>();
                }
            }

            AppDatabase.getInstance(this).messageDao().markMessagesAsReadByPeerOrName(currentAccount, peerId, peerName);

            messages.clear();
            for (MessageEntity m : dbMessages) {
                if (m != null) {
                    String txt = m.messageText != null ? m.messageText : "";
                    ChatMessage cm = new ChatMessage(m.id, txt, m.isSent, formatTime(m.timestamp), m.isPendingSync, m.mediaUrl, m.mediaType, m.reaction, m.replySender, m.replyText);
                    cm.timestamp = m.timestamp;
                    cm.msgId = m.msgId;
                    cm.status = m.status;
                    messages.add(cm);
                }
            }
            updateAiSmartReplies();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateAiSmartReplies() {
        if (b == null || messages == null || messages.isEmpty()) {
            if (b != null) b.aiChipsScroll.setVisibility(View.GONE);
            return;
        }

        ChatMessage lastIncoming = null;
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage msg = messages.get(i);
            if (msg != null && !msg.sent) {
                lastIncoming = msg;
                break;
            }
        }

        if (lastIncoming == null) {
            b.aiChipsScroll.setVisibility(View.GONE);
            return;
        }

        List<String> smartReplies = AiSmartReplyEngine.generateSmartReplies(lastIncoming.text, peerName);
        if (smartReplies == null || smartReplies.isEmpty()) {
            b.aiChipsScroll.setVisibility(View.GONE);
            return;
        }

        b.aiChipsContainer.removeAllViews();
        for (String replyText : smartReplies) {
            TextView chip = new TextView(this);
            chip.setText("✨ " + replyText);
            chip.setTextSize(13);
            chip.setTextColor(getColor(R.color.text_primary));
            chip.setBackgroundResource(R.drawable.bg_ai_chip);
            chip.setPadding(28, 14, 28, 14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.setMargins(8, 4, 8, 4);
            chip.setLayoutParams(lp);

            chip.setOnClickListener(v -> {
                b.messageInput.setText(replyText);
                b.messageInput.setSelection(replyText.length());
            });

            b.aiChipsContainer.addView(chip);
        }

        b.aiChipsScroll.setVisibility(View.VISIBLE);
    }

    private void updateConnectionUI() {
        if (b == null || isFinishing() || isDestroyed()) return;

        try {
            SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
            boolean isDemoMode = prefs.getBoolean("demo_mode", false);

            boolean isConnected = isDemoMode || MeshManager.getInstance(this).isPeerConnected(peerId);

            if (isConnected) {
                b.peerStatus.setText(R.string.online);
                b.peerStatus.setTextColor(0xFFFFFFFF);
                b.offlineBanner.setVisibility(View.GONE);
            } else {
                b.peerStatus.setText(lastSeenText());
                b.peerStatus.setTextColor(0xFFD1FAE5);
                b.offlineBanner.setVisibility(View.VISIBLE);
                b.offlineBanner.setText("Peer is offline. Messages will be queued and sent automatically when peer reconnects.");
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            MeshManager.getInstance(this).addListener(this);
            updateConnectionUI();
            loadMessagesFromDatabase();
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            String currentAccount = getCurrentAccountUser();
            AppDatabase.getInstance(this).messageDao().markMessagesAsReadByPeerOrName(currentAccount, peerId, peerName);
            MeshManager.getInstance(this).removeListener(this);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String lastSeenText() {
        long ts = MeshManager.getInstance(this).getLastSeen(peerId);
        if (ts <= 0) return "Offline";
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(ts);
        String time = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(ts));
        boolean sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR);
        int dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR);
        if (sameYear && dayDiff == 0) return "last seen today at " + time;
        if (sameYear && dayDiff == 1) return "last seen yesterday at " + time;
        return "last seen " + new SimpleDateFormat("d MMM", Locale.getDefault()).format(new Date(ts)) + " at " + time;
    }

    @Override
    public void onPeerTyping(String endpointId, String typingPeerId, String typingPeerName, boolean typing) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || b == null) return;
            if (!peerId.equals(typingPeerId)) return;
            b.peerStatus.setText(R.string.typing);
            b.peerStatus.setTextColor(0xFFFFFFFF);
            uiHandler.removeCallbacks(typingTimeout);
            uiHandler.postDelayed(typingTimeout, 3000);
        });
    }

    @Override
    public void onPeerDiscovered(String endpointId, String discoveredPeerId, String discoveredName) {}

    /** A delivered / read receipt came in for a message we sent: redraw the ticks. */
    @Override
    public void onMessageStatusChanged(String statusPeerId) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || b == null || !peerId.equals(statusPeerId)) return;
            loadMessagesFromDatabase();
            if (adapter != null) adapter.notifyDataSetChanged();
        });
    }

    @Override
    public void onPeerProfileUpdated(String updatedPeerId) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || b == null || !peerId.equals(updatedPeerId)) return;
            AvatarStore.apply(b.peerAvatar, peerId);
        });
    }

    @Override
    public void onPayloadProgress(String endpointId, long payloadId, int percent) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || messages == null || messages.isEmpty()) return;
            ChatMessage lastMsg = messages.get(messages.size() - 1);
            if (lastMsg != null && lastMsg.sent) {
                lastMsg.progressPercent = percent;
                if (adapter != null) {
                    adapter.notifyItemChanged(messages.size() - 1);
                }
            }
        });
    }

    @Override
    public void onPeerConnected(String endpointId, String connectedPeerId, String connectedName) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            updateConnectionUI();
            loadMessagesFromDatabase();
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
            if (peerId.equals(connectedPeerId)) {
                Toast.makeText(this, peerName + " is back online! Queued messages sent.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onPeerDisconnected(String endpointId) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                updateConnectionUI();
            }
        });
    }

    @Override
    public void onMessageReceived(String endpointId, String senderId, String senderName, String messageText) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (!peerId.equals(senderId)) return; // someone else's message: not this chat
            loadMessagesFromDatabase();
            if (adapter != null) {
                adapter.notifyDataSetChanged();
                if (!messages.isEmpty() && b != null) {
                    b.messagesList.scrollToPosition(messages.size() - 1);
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacks(typingTimeout);
        if (mediaRecorder != null) {
            // Leaving the chat mid-recording must not keep the microphone busy.
            try { mediaRecorder.stop(); } catch (Exception ignored) {}
            try { mediaRecorder.release(); } catch (Exception ignored) {}
            mediaRecorder = null;
        }
        b = null;
    }
}
