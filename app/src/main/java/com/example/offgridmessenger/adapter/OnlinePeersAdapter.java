package com.example.offgridmessenger.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.mesh.PeerInfo;
import com.example.offgridmessenger.util.AvatarStore;
import java.util.List;

public class OnlinePeersAdapter extends RecyclerView.Adapter<OnlinePeersAdapter.ViewHolder> {

    public interface OnPeerClickListener {
        void onPeerClick(PeerInfo peer);
    }

    private final List<PeerInfo> peers;
    private final OnPeerClickListener listener;

    public OnlinePeersAdapter(List<PeerInfo> peers, OnPeerClickListener listener) {
        this.peers = peers;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_online_peer, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        if (peers == null || position < 0 || position >= peers.size()) return;
        PeerInfo peer = peers.get(position);
        if (peer == null) return;

        holder.peerName.setText(peer.name != null ? peer.name : "Peer");
        if (peer.name != null && !peer.name.trim().isEmpty()) {
            holder.peerAvatar.setText(peer.name.trim().substring(0, 1).toUpperCase());
        } else {
            holder.peerAvatar.setText("P");
        }
        AvatarStore.apply(holder.peerAvatar, peer.id);

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onPeerClick(peer);
        });
    }

    @Override
    public int getItemCount() {
        return peers != null ? peers.size() : 0;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView peerAvatar;
        TextView peerName;
        View onlineStatusDot;

        ViewHolder(View itemView) {
            super(itemView);
            peerAvatar = itemView.findViewById(R.id.peerAvatar);
            peerName = itemView.findViewById(R.id.peerName);
            onlineStatusDot = itemView.findViewById(R.id.onlineStatusDot);
        }
    }
}
