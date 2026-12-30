package com.example.offgridmessenger.adapter;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.model.ChatMessage;
import com.example.offgridmessenger.model.MessageStatus;
import com.example.offgridmessenger.ui.dialogs.ImageViewerDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MessageAdapter extends RecyclerView.Adapter<MessageAdapter.ViewHolder> {
    private static final String TAG = "MessageAdapter";

    public interface OnMessageActionListener {
        void onReplyRequested(ChatMessage message);
        void onReactionSelected(ChatMessage message, String emoji);
        default void onDeleteRequested(ChatMessage message) {}
        default void onQuotedReplyClicked(ChatMessage message) {}
    }

    private final List<ChatMessage> messages;
    private final OnMessageActionListener listener;
    private MediaPlayer mediaPlayer;

    public MessageAdapter(List<ChatMessage> messages, OnMessageActionListener listener) {
        this.messages = messages;
        this.listener = listener;
    }

    public MessageAdapter(List<ChatMessage> messages) {
        this(messages, null);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.row_message, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        if (messages == null || position < 0 || position >= messages.size()) return;
        ChatMessage m = messages.get(position);
        if (m == null) return;

        // Text Content
        if (m.text != null && !m.text.trim().isEmpty()) {
            holder.messageText.setVisibility(View.VISIBLE);
            holder.messageText.setText(m.text);
        } else {
            holder.messageText.setVisibility(View.GONE);
        }

        // Date separator (Today / Yesterday / date) when the day changes
        boolean showDate = m.timestamp > 0 && (position == 0
            || messages.get(position - 1) == null
            || !isSameDay(messages.get(position - 1).timestamp, m.timestamp));
        if (showDate) {
            holder.dateHeader.setVisibility(View.VISIBLE);
            holder.dateHeader.setText(dayLabel(m.timestamp));
        } else {
            holder.dateHeader.setVisibility(View.GONE);
        }

        // Timestamp & Status & Transfer Progress Percentage
        String timeStr = m.time != null ? m.time : "";
        SpannableStringBuilder timeLine = new SpannableStringBuilder(timeStr);
        if (m.sent) {
            timeLine.append("  ");
            // A queued message is not being transferred, so it never shows a progress percentage.
            boolean transferring = m.status >= MessageStatus.SENT && m.progressPercent >= 0 && m.progressPercent < 100;
            if (transferring) {
                timeLine.append("⌛ " + m.progressPercent + "%");
            } else {
                int start = timeLine.length();
                timeLine.append(MessageStatus.tick(m.status)).append(" ").append(MessageStatus.label(m.status));
                if (m.status == MessageStatus.READ) {
                    timeLine.setSpan(new ForegroundColorSpan(holder.itemView.getContext().getColor(R.color.blue)),
                            start, timeLine.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        holder.messageTime.setText(timeLine);

        // Background Bubble & Text Color Contrast
        holder.messageBubble.setBackgroundResource(m.sent ? R.drawable.bg_bubble_sent : R.drawable.bg_bubble_received);
        holder.messageContainer.setGravity(m.sent ? Gravity.END : Gravity.START);

        int textClr = holder.itemView.getContext().getColor(m.sent ? R.color.bubble_sent_text : R.color.bubble_received_text);
        int timeClr = holder.itemView.getContext().getColor(m.sent ? R.color.bubble_sent_time : R.color.bubble_received_time);

        holder.messageText.setTextColor(textClr);
        holder.messageTime.setTextColor(timeClr);
        holder.audioTitle.setTextColor(textClr);

        ViewGroup.LayoutParams params = holder.bubbleWrapper.getLayoutParams();
        if (params instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams bubbleParams = (LinearLayout.LayoutParams) params;
            bubbleParams.gravity = m.sent ? Gravity.END : Gravity.START;
            holder.bubbleWrapper.setLayoutParams(bubbleParams);
        }

        // Quoted Reply Preview
        if (m.replySender != null && !m.replySender.isEmpty()) {
            holder.quotedReplyLayout.setVisibility(View.VISIBLE);
            holder.quotedReplySender.setText("Replying to " + m.replySender);
            holder.quotedReplyText.setText(m.replyText != null ? m.replyText : "");
            holder.quotedReplyLayout.setOnClickListener(v -> {
                if (listener != null) listener.onQuotedReplyClicked(m);
            });
        } else {
            holder.quotedReplyLayout.setVisibility(View.GONE);
        }

        // Image Media Rendering & Open in Full-Screen Gallery Viewer
        if ("image".equalsIgnoreCase(m.mediaType) && m.mediaUrl != null && !m.mediaUrl.isEmpty()) {
            holder.messageImage.setVisibility(View.VISIBLE);
            try {
                byte[] decodedBytes = Base64.decode(m.mediaUrl, Base64.DEFAULT);
                Bitmap bitmap = BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.length);
                if (bitmap != null) {
                    holder.messageImage.setImageBitmap(bitmap);
                    holder.messageImage.setOnClickListener(v -> {
                        try {
                            if (v.getContext() instanceof FragmentActivity) {
                                FragmentActivity activity = (FragmentActivity) v.getContext();
                                ImageViewerDialog.newInstance(m.mediaUrl)
                                        .show(activity.getSupportFragmentManager(), "image_viewer");
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "Error opening photo viewer", e);
                        }
                    });
                }
            } catch (Exception e) {
                Log.e(TAG, "Error decoding base64 image", e);
            }
        } else {
            holder.messageImage.setVisibility(View.GONE);
        }

        // Professional WhatsApp-Style Audio Voice Note Player Rendering with Dynamic Duration
        if ("audio".equalsIgnoreCase(m.mediaType) && m.mediaUrl != null && !m.mediaUrl.isEmpty()) {
            holder.audioLayout.setVisibility(View.VISIBLE);
            String totalDurationStr = getAudioDurationString(holder.itemView.getContext(), m.mediaUrl, m.id);
            holder.audioTitle.setText(totalDurationStr);
            holder.audioSeekBar.setProgress(0);
            holder.audioPlayButton.setText("▶");

            holder.audioPlayButton.setOnClickListener(v -> {
                try {
                    if (mediaPlayer != null) {
                        mediaPlayer.release();
                    }
                    mediaPlayer = new MediaPlayer();
                    String playPath = m.mediaUrl;
                    if (!new File(m.mediaUrl).exists()) {
                        byte[] audioBytes = Base64.decode(m.mediaUrl, Base64.DEFAULT);
                        File tempAudio = new File(v.getContext().getCacheDir(), "audio_" + m.id + ".m4a");
                        if (!tempAudio.exists() || tempAudio.length() != audioBytes.length) {
                            FileOutputStream fos = new FileOutputStream(tempAudio);
                            fos.write(audioBytes);
                            fos.close();
                        }
                        playPath = tempAudio.getAbsolutePath();
                    }
                    mediaPlayer.setDataSource(playPath);
                    mediaPlayer.prepare();
                    mediaPlayer.start();
                    holder.audioPlayButton.setText("⏸");

                    int totalDuration = mediaPlayer.getDuration();
                    holder.audioSeekBar.setMax(totalDuration);

                    Handler progressHandler = new Handler(Looper.getMainLooper());
                    Runnable updateRunnable = new Runnable() {
                        @Override
                        public void run() {
                            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                                int currentPos = mediaPlayer.getCurrentPosition();
                                holder.audioSeekBar.setProgress(currentPos);
                                int seconds = (currentPos / 1000) % 60;
                                int minutes = (currentPos / 1000) / 60;
                                holder.audioTitle.setText(String.format(Locale.getDefault(), "%d:%02d", minutes, seconds));
                                progressHandler.postDelayed(this, 100);
                            }
                        }
                    };
                    progressHandler.post(updateRunnable);

                    mediaPlayer.setOnCompletionListener(mp -> {
                        holder.audioPlayButton.setText("▶");
                        holder.audioSeekBar.setProgress(0);
                        holder.audioTitle.setText(totalDurationStr);
                    });
                } catch (Exception e) {
                    Log.e(TAG, "Error playing audio voice note", e);
                }
            });
        } else {
            holder.audioLayout.setVisibility(View.GONE);
        }

        // Emoji Reaction Badge
        if (m.reaction != null && !m.reaction.trim().isEmpty()) {
            holder.reactionBadge.setVisibility(View.VISIBLE);
            holder.reactionBadge.setText(m.reaction);
        } else {
            holder.reactionBadge.setVisibility(View.GONE);
        }

        // Long-Press Floating WhatsApp Emoji Reaction & Delete Bar
        holder.messageBubble.setOnLongClickListener(v -> {
            try {
                View popupView = LayoutInflater.from(v.getContext()).inflate(R.layout.popup_emoji_reaction_bar, null);
                PopupWindow popupWindow = new PopupWindow(
                    popupView,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    true
                );
                popupWindow.setElevation(16f);

                View.OnClickListener emojiClick = btn -> {
                    String emoji = ((TextView) btn).getText().toString();
                    if ("↩️".equals(emoji)) {
                        if (listener != null) listener.onReplyRequested(m);
                    } else if ("📋".equals(emoji)) {
                        copyToClipboard(btn.getContext(), m);
                    } else if ("🗑️".equals(emoji)) {
                        if (listener != null) listener.onDeleteRequested(m);
                    } else {
                        if (listener != null) listener.onReactionSelected(m, emoji);
                    }
                    popupWindow.dismiss();
                };

                popupView.findViewById(R.id.emojiHeart).setOnClickListener(emojiClick);
                popupView.findViewById(R.id.emojiLike).setOnClickListener(emojiClick);
                popupView.findViewById(R.id.emojiLaugh).setOnClickListener(emojiClick);
                popupView.findViewById(R.id.emojiWow).setOnClickListener(emojiClick);
                popupView.findViewById(R.id.emojiSad).setOnClickListener(emojiClick);
                popupView.findViewById(R.id.emojiFire).setOnClickListener(emojiClick);
                popupView.findViewById(R.id.replyOption).setOnClickListener(emojiClick);
                popupView.findViewById(R.id.copyOption).setOnClickListener(emojiClick);
                popupView.findViewById(R.id.deleteOption).setOnClickListener(emojiClick);

                popupWindow.showAsDropDown(v, 0, -v.getHeight() - 80);
            } catch (Exception e) {
                Log.e(TAG, "Error showing emoji reaction popup bar", e);
            }
            return true;
        });
    }

    private String getAudioDurationString(Context context, String mediaUrl, long messageId) {
        if (mediaUrl == null || mediaUrl.isEmpty()) return "0:00";
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            String path = mediaUrl;
            if (!new File(mediaUrl).exists()) {
                byte[] audioBytes = Base64.decode(mediaUrl, Base64.DEFAULT);
                File tempAudio = new File(context.getCacheDir(), "audio_dur_" + messageId + ".m4a");
                if (!tempAudio.exists() || tempAudio.length() != audioBytes.length) {
                    FileOutputStream fos = new FileOutputStream(tempAudio);
                    fos.write(audioBytes);
                    fos.close();
                }
                path = tempAudio.getAbsolutePath();
            }
            retriever.setDataSource(path);
            String durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (durationStr != null) {
                long durationMs = Long.parseLong(durationStr);
                long seconds = (durationMs / 1000) % 60;
                long minutes = (durationMs / 1000) / 60;
                return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error retrieving audio duration", e);
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {}
        }
        return "0:00";
    }

    private void copyToClipboard(Context context, ChatMessage m) {
        if (m == null || m.text == null || m.text.trim().isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("message", m.text));
            Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean isSameDay(long a, long b) {
        Calendar ca = Calendar.getInstance();
        Calendar cb = Calendar.getInstance();
        ca.setTimeInMillis(a);
        cb.setTimeInMillis(b);
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR)
            && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR);
    }

    private static String dayLabel(long ts) {
        long now = System.currentTimeMillis();
        if (isSameDay(ts, now)) return "Today";
        if (isSameDay(ts, now - 24L * 60 * 60 * 1000)) return "Yesterday";
        return new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new Date(ts));
    }

    @Override
    public int getItemCount() {
        return messages != null ? messages.size() : 0;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        LinearLayout messageContainer;
        RelativeLayout bubbleWrapper;
        LinearLayout messageBubble;
        LinearLayout quotedReplyLayout;
        TextView quotedReplySender;
        TextView quotedReplyText;
        ImageView messageImage;
        LinearLayout audioLayout;
        TextView audioPlayButton;
        SeekBar audioSeekBar;
        TextView audioTitle;
        TextView messageText;
        TextView messageTime;
        TextView reactionBadge;
        TextView dateHeader;

        ViewHolder(View itemView) {
            super(itemView);
            messageContainer = itemView.findViewById(R.id.messageContainer);
            bubbleWrapper = itemView.findViewById(R.id.bubbleWrapper);
            messageBubble = itemView.findViewById(R.id.messageBubble);
            quotedReplyLayout = itemView.findViewById(R.id.quotedReplyLayout);
            quotedReplySender = itemView.findViewById(R.id.quotedReplySender);
            quotedReplyText = itemView.findViewById(R.id.quotedReplyText);
            messageImage = itemView.findViewById(R.id.messageImage);
            audioLayout = itemView.findViewById(R.id.audioLayout);
            audioPlayButton = itemView.findViewById(R.id.audioPlayButton);
            audioSeekBar = itemView.findViewById(R.id.audioSeekBar);
            audioTitle = itemView.findViewById(R.id.audioTitle);
            messageText = itemView.findViewById(R.id.messageText);
            messageTime = itemView.findViewById(R.id.messageTime);
            reactionBadge = itemView.findViewById(R.id.reactionBadge);
            dateHeader = itemView.findViewById(R.id.dateHeader);
        }
    }
}
