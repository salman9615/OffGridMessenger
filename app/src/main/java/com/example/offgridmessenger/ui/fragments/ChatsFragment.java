package com.example.offgridmessenger.ui.fragments;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.adapter.ConversationAdapter;
import com.example.offgridmessenger.adapter.OnlinePeersAdapter;
import com.example.offgridmessenger.databinding.FragmentChatsBinding;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.MessageEntity;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.mesh.PeerInfo;
import com.example.offgridmessenger.model.Conversation;
import com.example.offgridmessenger.ui.ChatActivity;
import com.example.offgridmessenger.ui.HomeActivity;
import com.example.offgridmessenger.util.Session;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class ChatsFragment extends Fragment implements MeshManager.MeshListener {
    private static final String TAG = "ChatsFragment";

    private FragmentChatsBinding b;
    private List<Conversation> allConversations = new ArrayList<>();
    private String searchQuery = "";

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        b = FragmentChatsBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        if (getContext() != null) {
            SharedPreferences prefs = getContext().getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
            String name = prefs.getString("fullName", "User").trim();
            b.welcomeTitle.setText(getString(R.string.dashboard_hello, name));
        }

        b.chatsList.setLayoutManager(new LinearLayoutManager(getContext()));
        b.onlinePeersList.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));

        b.searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int bf, int c) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s == null ? "" : s.toString().trim().toLowerCase();
                showConversations();
            }
        });

        b.newChatFab.setOnClickListener(v -> {
            if (getActivity() instanceof HomeActivity) {
                ((HomeActivity) getActivity()).openTab(HomeActivity.TAB_NEARBY);
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getContext() != null) {
            MeshManager.getInstance(getContext()).addListener(this);
        }
        loadAndUpdateConversations();
        updateMeshStatus();
        updateOnlinePeersCarousel();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (getContext() != null) {
            MeshManager.getInstance(getContext()).removeListener(this);
        }
    }

    private String getCurrentAccountUser() {
        if (getContext() == null) return "default";
        return Session.username(getContext(), "default").toLowerCase().trim();
    }

    private void updateMeshStatus() {
        if (getContext() == null || b == null) return;
        MeshManager meshManager = MeshManager.getInstance(requireContext());
        int connectedCount = meshManager.getConnectedPeers().size();
        int discoveredCount = meshManager.getDiscoveredPeers().size();

        if (connectedCount > 0) {
            b.meshStatusText.setText(getString(R.string.active_peers_status, connectedCount));
        } else if (discoveredCount > 0) {
            b.meshStatusText.setText(getString(R.string.scanning_peers_status, discoveredCount));
        } else {
            b.meshStatusText.setText(R.string.mesh_active_searching);
        }
    }

    private void updateOnlinePeersCarousel() {
        if (getContext() == null || b == null) return;
        MeshManager mm = MeshManager.getInstance(requireContext());
        Map<String, PeerInfo> connected = mm.getConnectedPeers();
        Map<String, PeerInfo> discovered = mm.getDiscoveredPeers();

        List<PeerInfo> onlinePeers = new ArrayList<>(connected.values());
        for (PeerInfo p : discovered.values()) {
            if (!onlinePeers.contains(p)) {
                onlinePeers.add(p);
            }
        }

        if (onlinePeers.isEmpty()) {
            b.onlineSection.setVisibility(View.GONE);
        } else {
            b.onlineSection.setVisibility(View.VISIBLE);
            OnlinePeersAdapter adapter = new OnlinePeersAdapter(onlinePeers, peer -> {
                if (peer != null && peer.id != null) {
                    Intent intent = new Intent(getContext(), ChatActivity.class);
                    intent.putExtra("EXTRA_PEER_ID", peer.id);
                    intent.putExtra("EXTRA_PEER_NAME", peer.name != null ? peer.name.trim() : "Peer");
                    startActivity(intent);
                }
            });
            b.onlinePeersList.setAdapter(adapter);
        }
    }

    private void loadAndUpdateConversations() {
        if (getContext() == null || b == null) return;

        allConversations = loadConversations();
        showConversations();
    }

    private void showConversations() {
        if (getContext() == null || b == null) return;

        List<Conversation> conversations = new ArrayList<>();
        for (Conversation c : allConversations) {
            if (searchQuery.isEmpty() || (c.name != null && c.name.toLowerCase().contains(searchQuery))) {
                conversations.add(c);
            }
        }

        boolean showEmptyState = conversations.isEmpty();
        b.emptyState.setVisibility(showEmptyState ? View.VISIBLE : View.GONE);
        b.chatsList.setVisibility(showEmptyState ? View.GONE : View.VISIBLE);

        ConversationAdapter adapter = new ConversationAdapter(conversations, this::openChat);
        adapter.setContextActionListener((action, conv) -> {
            if (conv == null || conv.peerId == null || getContext() == null) return;
            if (action == ConversationAdapter.ACTION_OPEN) {
                openChat(conv);
            } else if (action == ConversationAdapter.ACTION_MARK_READ) {
                AppDatabase.getInstance(getContext()).messageDao().markMessagesAsRead(getCurrentAccountUser(), conv.peerId);
                MeshManager.getInstance(getContext()).sendReadReceipts(conv.peerId);
                loadAndUpdateConversations();
            } else if (action == ConversationAdapter.ACTION_PIN) {
                togglePin(conv.peerId);
                loadAndUpdateConversations();
            } else if (action == ConversationAdapter.ACTION_DELETE) {
                new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.delete_conversation_title)
                    .setMessage(getString(R.string.delete_conversation_prompt, conv.name))
                    .setPositiveButton(R.string.delete, (d, w) -> {
                        AppDatabase.getInstance(requireContext()).messageDao().deleteConversation(getCurrentAccountUser(), conv.peerId);
                        loadAndUpdateConversations();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            }
        });
        b.chatsList.setAdapter(adapter);
    }

    private void openChat(Conversation conv) {
        if (conv != null && conv.peerId != null && !conv.peerId.isEmpty()) {
            Intent intent = new Intent(getContext(), ChatActivity.class);
            intent.putExtra("EXTRA_PEER_ID", conv.peerId);
            intent.putExtra("EXTRA_PEER_NAME", conv.name != null ? conv.name.trim() : "Peer");
            startActivity(intent);
        }
    }

    private Set<String> getPins() {
        if (getContext() == null) return new HashSet<>();
        SharedPreferences p = getContext().getSharedPreferences("offgrid_pins", Context.MODE_PRIVATE);
        return new HashSet<>(p.getStringSet("pins_" + getCurrentAccountUser(), new HashSet<>()));
    }

    private void togglePin(String peerId) {
        if (getContext() == null || peerId == null) return;
        Set<String> pins = getPins();
        if (!pins.remove(peerId)) pins.add(peerId);
        getContext().getSharedPreferences("offgrid_pins", Context.MODE_PRIVATE)
            .edit().putStringSet("pins_" + getCurrentAccountUser(), pins).apply();
    }

    private String formatTime(long timestamp) {
        if (timestamp <= 0) return getString(R.string.now);
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("h:mm a", Locale.getDefault());
            return sdf.format(new Date(timestamp));
        } catch (Exception e) {
            return getString(R.string.now);
        }
    }

    private List<Conversation> loadConversations() {
        List<Conversation> list = new ArrayList<>();
        if (getContext() != null) {
            try {
                AppDatabase db = AppDatabase.getInstance(getContext());
                String currentAccount = getCurrentAccountUser();
                Set<String> pins = getPins();
                List<String> peers = db.messageDao().getPeersWithMessages(currentAccount);
                if (peers != null) {
                    for (String peerId : peers) {
                        if (peerId != null && !peerId.trim().isEmpty()) {
                            MessageEntity lastMsg = db.messageDao().getLastMessageForPeer(currentAccount, peerId);
                            int unreadCount = db.messageDao().getUnreadCountForPeer(currentAccount, peerId);
                            String peerName = (lastMsg != null && lastMsg.peerName != null && !lastMsg.peerName.trim().isEmpty())
                                    ? lastMsg.peerName : "Peer";
                            String msg = (lastMsg != null && lastMsg.messageText != null) ? lastMsg.messageText : "";
                            String timeStr = (lastMsg != null && lastMsg.timestamp > 0) ? formatTime(lastMsg.timestamp) : getString(R.string.now);
                            long ts = (lastMsg != null) ? lastMsg.timestamp : 0L;
                            list.add(new Conversation(peerId, peerName, msg, timeStr, unreadCount, ts, pins.contains(peerId)));
                        }
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error loading conversations from database", e);
            }
        }

        if (getContext() != null) {
            SharedPreferences prefs = getContext().getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
            boolean isDemoMode = prefs.getBoolean("demo_mode", false);

            if (list.isEmpty() && isDemoMode) {
                long now = System.currentTimeMillis();
                list = new ArrayList<>();
                list.add(new Conversation("demo:ali", "Ali", "Are we meeting nearby?", "10:42", 2, now - 1000L, false));
                list.add(new Conversation("demo:ayesha", "Ayesha", "Message delivered", "Yesterday", 0, now - 2000L, false));
                list.add(new Conversation("demo:hamza", "Hamza", "See you soon", "Mon", 0, now - 3000L, false));
            }
        }

        Collections.sort(list, (a, c) -> {
            if (a.pinned != c.pinned) return a.pinned ? -1 : 1;
            return Long.compare(c.timestamp, a.timestamp);
        });

        return list;
    }

    @Override
    public void onPeerDiscovered(String endpointId, String peerId, String peerName) {
        if (getActivity() != null) getActivity().runOnUiThread(() -> {
            updateMeshStatus();
            updateOnlinePeersCarousel();
        });
    }

    @Override
    public void onPeerConnected(String endpointId, String peerId, String peerName) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                updateMeshStatus();
                updateOnlinePeersCarousel();
                loadAndUpdateConversations();
            });
        }
    }

    @Override
    public void onPeerProfileUpdated(String peerId) {
        if (getActivity() != null) getActivity().runOnUiThread(() -> {
            loadAndUpdateConversations();
            updateOnlinePeersCarousel();
        });
    }

    @Override
    public void onPeerDisconnected(String endpointId) {
        if (getActivity() != null) getActivity().runOnUiThread(() -> {
            updateMeshStatus();
            updateOnlinePeersCarousel();
        });
    }

    @Override
    public void onMessageReceived(String endpointId, String peerId, String peerName, String messageText) {
        if (getActivity() != null) getActivity().runOnUiThread(this::loadAndUpdateConversations);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
