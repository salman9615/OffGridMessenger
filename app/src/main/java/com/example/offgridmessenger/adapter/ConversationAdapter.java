package com.example.offgridmessenger.adapter;

import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.util.AvatarStore;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.model.Conversation;
import java.util.List;

public class ConversationAdapter extends RecyclerView.Adapter<ConversationAdapter.H> {
    public interface OnConversationClickListener {
        void onConversationClick(Conversation conversation);
    }

    /** Context-menu actions shown when a conversation row is long-pressed. */
    public static final int ACTION_OPEN = 1;
    public static final int ACTION_MARK_READ = 2;
    public static final int ACTION_DELETE = 3;
    public static final int ACTION_PIN = 4;

    private static final int[] AVATAR_COLORS = {
        0xFF059669, 0xFF2563EB, 0xFF7C3AED, 0xFFDB2777, 0xFFEA580C, 0xFF0891B2, 0xFF65A30D, 0xFFB45309
    };

    public interface OnContextActionListener {
        void onContextAction(int action, Conversation conversation);
    }

    private final List<Conversation> data;
    private final OnConversationClickListener listener;
    private OnContextActionListener contextListener;

    public void setContextActionListener(OnContextActionListener l) {
        this.contextListener = l;
    }

    public ConversationAdapter(List<Conversation> d, OnConversationClickListener l) {
        data = d;
        listener = l;
    }

    public ConversationAdapter(List<Conversation> d, Runnable r) {
        data = d;
        listener = conversation -> r.run();
    }

    @NonNull
    @Override
    public H onCreateViewHolder(@NonNull ViewGroup p, int t) {
        return new H(LayoutInflater.from(p.getContext()).inflate(R.layout.row_conversation, p, false));
    }

    @Override
    public void onBindViewHolder(@NonNull H h, int i) {
        Conversation x = data.get(i);
        if (x == null) return;

        String nameStr = (x.name != null && !x.name.isEmpty()) ? x.name : "Peer";
        String msgStr = x.message != null ? x.message : "";
        String timeStr = x.time != null ? x.time : "";

        h.name.setText(x.pinned ? "📌 " + nameStr : nameStr);
        h.message.setText(msgStr);
        h.time.setText(timeStr);
        h.avatar.setText(nameStr.length() > 0 ? nameStr.substring(0, 1).toUpperCase() : "P");
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(AVATAR_COLORS[Math.abs(nameStr.toLowerCase().hashCode()) % AVATAR_COLORS.length]);
        h.avatar.setBackground(circle);
        AvatarStore.apply(h.avatar, x.peerId); // the peer's photo, if they sent one

        if (h.statusDot != null) {
            boolean isConnected = MeshManager.getInstance(h.itemView.getContext()).isPeerConnected(x.peerId);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(isConnected ? 0xFF2DD4BF : 0xFFF59E0B);
            dotBg.setStroke((int) (2 * h.itemView.getResources().getDisplayMetrics().density), 0xFFFFFFFF);
            h.statusDot.setBackground(dotBg);
        }

        if (x.unreadCount > 0) {
            h.unreadBadge.setVisibility(View.VISIBLE);
            h.unreadBadge.setText(x.unreadCount > 99 ? "99+" : String.valueOf(x.unreadCount));
        } else {
            h.unreadBadge.setVisibility(View.GONE);
        }

        h.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onConversationClick(x);
        });

        // Context menu (long press on a conversation)
        h.itemView.setOnCreateContextMenuListener((menu, v, info) -> {
            menu.setHeaderTitle(nameStr);
            menu.add(Menu.NONE, ACTION_OPEN, 0, R.string.ctx_open_chat)
                .setOnMenuItemClickListener(item -> { notifyAction(ACTION_OPEN, x); return true; });
            menu.add(Menu.NONE, ACTION_MARK_READ, 1, R.string.ctx_mark_read)
                .setOnMenuItemClickListener(item -> { notifyAction(ACTION_MARK_READ, x); return true; });
            menu.add(Menu.NONE, ACTION_PIN, 2, x.pinned ? R.string.ctx_unpin : R.string.ctx_pin)
                .setOnMenuItemClickListener(item -> { notifyAction(ACTION_PIN, x); return true; });
            menu.add(Menu.NONE, ACTION_DELETE, 3, R.string.ctx_delete_chat)
                .setOnMenuItemClickListener(item -> { notifyAction(ACTION_DELETE, x); return true; });
        });
    }

    private void notifyAction(int action, Conversation c) {
        if (contextListener != null) contextListener.onContextAction(action, c);
    }

    @Override
    public int getItemCount() {
        return data != null ? data.size() : 0;
    }

    static class H extends RecyclerView.ViewHolder {
        TextView name, message, time, avatar, unreadBadge;
        View statusDot;

        H(View v) {
            super(v);
            name = v.findViewById(R.id.name);
            message = v.findViewById(R.id.lastMessage);
            time = v.findViewById(R.id.time);
            avatar = v.findViewById(R.id.avatar);
            unreadBadge = v.findViewById(R.id.unreadBadge);
            statusDot = v.findViewById(R.id.statusDot);
        }
    }
}
