package com.example.offgridmessenger.ui.fragments;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.databinding.FragmentNearbyBinding;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.mesh.PeerInfo;
import com.example.offgridmessenger.ui.ChatActivity;
import com.example.offgridmessenger.util.Session;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.HashMap;
import com.example.offgridmessenger.util.AvatarStore;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class NearbyFragment extends Fragment implements MeshManager.MeshListener {

    private FragmentNearbyBinding b;
    private SectionedPeerAdapter adapter;
    private final List<ListItem> listItems = new ArrayList<>();
    private final Map<String, PeerInfo> incomingRequests = new HashMap<>();

    public static class PeerItem {
        public String endpointId;
        /** The peer's unique ID; the name below is only a label. */
        public String peerId;
        /** The peer's own name. This is what gets saved with messages. */
        public String name;
        /** What the list shows: the name, plus a short ID when another nearby peer has the same name. */
        public String label;
        public String status;
        public boolean isConnected;
        public boolean isIncomingRequest;

        public PeerItem(String endpointId, String peerId, String name, String label, String status, boolean isConnected, boolean isIncomingRequest) {
            this.endpointId = endpointId;
            this.peerId = peerId;
            this.name = name;
            this.label = label;
            this.status = status;
            this.isConnected = isConnected;
            this.isIncomingRequest = isIncomingRequest;
        }
    }

    public static class ListItem {
        public static final int TYPE_HEADER = 0;
        public static final int TYPE_ITEM = 1;

        public int type;
        public String headerTitle;
        public PeerItem peerItem;

        public ListItem(String headerTitle) {
            this.type = TYPE_HEADER;
            this.headerTitle = headerTitle;
        }

        public ListItem(PeerItem peerItem) {
            this.type = TYPE_ITEM;
            this.peerItem = peerItem;
        }
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        b = FragmentNearbyBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        b.scanSwitch.setOnCheckedChangeListener((v, on) -> {
            b.radar.setText(on ? "◎   SCANNING" : "Scan paused");
            if (b.radarPulseView != null) b.radarPulseView.setScanning(on);
            if (getContext() != null) {
                MeshManager mm = MeshManager.getInstance(requireContext());
                if (on) {
                    mm.startMesh(Session.username(requireContext(), "OffGridUser"));
                } else {
                    mm.stopMesh();
                }
                refreshPeerList();
            }
        });

        b.refreshScanButton.setOnClickListener(v -> {
            if (getContext() != null) {
                MeshManager mm = MeshManager.getInstance(requireContext());
                mm.stopMesh();
                mm.startMesh(Session.username(requireContext(), "OffGridUser"));
                refreshPeerList();
                Toast.makeText(getContext(), "Radar scan refreshed!", Toast.LENGTH_SHORT).show();
            }
        });

        ObjectAnimator pulse = ObjectAnimator.ofFloat(b.radar, "alpha", 0.45f, 1f);
        pulse.setDuration(1100);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.start();

        b.nearbyList.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new SectionedPeerAdapter(listItems, new OnPeerActionListener() {
            @Override
            public void onPeerClick(PeerItem item) {
                if (item.isConnected) {
                    Intent intent = new Intent(getContext(), ChatActivity.class);
                    intent.putExtra("EXTRA_PEER_ID", item.peerId);
                    intent.putExtra("EXTRA_PEER_NAME", item.name);
                    startActivity(intent);
                } else if (item.isIncomingRequest) {
                    MeshManager.getInstance(requireContext()).acceptConnection(item.endpointId);
                    MeshManager.getInstance(requireContext()).clearPendingRequest(item.peerId);
                    incomingRequests.remove(item.endpointId);
                    refreshPeerList();
                    Toast.makeText(getContext(), "Connecting with " + item.label + "...", Toast.LENGTH_SHORT).show();
                } else if (item.endpointId != null && !item.endpointId.isEmpty()) {
                    MeshManager.getInstance(requireContext()).trackOutgoingRequest(item.peerId);
                    MeshManager.getInstance(requireContext()).connectToPeer(item.endpointId);
                    item.status = "Request Sent (Pending...)";
                    adapter.notifyDataSetChanged();
                    Toast.makeText(getContext(), "Friend Request sent to " + item.label + "! Waiting for acceptance.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onPeerDecline(PeerItem item) {
                MeshManager.getInstance(requireContext()).rejectConnection(item.endpointId);
                MeshManager.getInstance(requireContext()).clearPendingRequest(item.peerId);
                incomingRequests.remove(item.endpointId);
                refreshPeerList();
                Toast.makeText(getContext(), "Declined request from " + item.label, Toast.LENGTH_SHORT).show();
            }
        });
        b.nearbyList.setAdapter(adapter);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getContext() != null) {
            MeshManager.getInstance(getContext()).addListener(this);
            refreshPeerList();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (getContext() != null) {
            MeshManager.getInstance(getContext()).removeListener(this);
        }
    }

    private void refreshPeerList() {
        if (getContext() == null || getActivity() == null) return;

        SharedPreferences prefs = requireContext().getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
        boolean isDemoMode = prefs.getBoolean("demo_mode", false);

        listItems.clear();

        List<PeerItem> connectedList = new ArrayList<>();
        List<PeerItem> requestsList = new ArrayList<>();
        List<PeerItem> newDiscoveredList = new ArrayList<>();

        if (isDemoMode) {
            connectedList.add(new PeerItem("demo_1", "demo:ali", "Ali", "Ali", "Connected", true, false));
            newDiscoveredList.add(new PeerItem("demo_2", "demo:ayesha", "Ayesha", "Ayesha", "Discovered", false, false));
            newDiscoveredList.add(new PeerItem("demo_3", "demo:hamza", "Hamza", "Hamza", "Connecting", false, false));
        } else {
            MeshManager meshManager = MeshManager.getInstance(requireContext());
            Map<String, PeerInfo> connected = meshManager.getConnectedPeers();
            Map<String, PeerInfo> discovered = meshManager.getDiscoveredPeers();

            // Peers are told apart by ID, so two people with the same name both show up.
            Set<String> shownIds = new HashSet<>();
            for (Map.Entry<String, PeerInfo> entry : connected.entrySet()) {
                PeerInfo peer = entry.getValue();
                connectedList.add(new PeerItem(entry.getKey(), peer.id, peer.name, label(peer, connected.values(), discovered.values(), incomingRequests.values()), "Connected", true, false));
                shownIds.add(peer.id);
            }

            Map<String, PeerInfo> persistentRequests = meshManager.getPersistentPendingRequests();
            for (Map.Entry<String, PeerInfo> entry : incomingRequests.entrySet()) {
                PeerInfo peer = entry.getValue();
                if (!connected.containsKey(entry.getKey())) {
                    requestsList.add(new PeerItem(entry.getKey(), peer.id, peer.name, label(peer, connected.values(), discovered.values(), incomingRequests.values(), persistentRequests.values()), "Incoming Request", false, true));
                    shownIds.add(peer.id);
                }
            }

            for (Map.Entry<String, PeerInfo> entry : persistentRequests.entrySet()) {
                PeerInfo peer = entry.getValue();
                if (!connected.containsKey(entry.getKey()) && !shownIds.contains(peer.id)) {
                    requestsList.add(new PeerItem(entry.getKey(), peer.id, peer.name, label(peer, connected.values(), discovered.values(), incomingRequests.values(), persistentRequests.values()), "Incoming Request", false, true));
                    shownIds.add(peer.id);
                }
            }

            for (Map.Entry<String, PeerInfo> entry : discovered.entrySet()) {
                PeerInfo peer = entry.getValue();
                if (!connected.containsKey(entry.getKey())
                        && !incomingRequests.containsKey(entry.getKey())
                        && shownIds.add(peer.id)) {
                    newDiscoveredList.add(new PeerItem(entry.getKey(), peer.id, peer.name, label(peer, connected.values(), discovered.values(), incomingRequests.values()), "Discovered", false, false));
                }
            }
        }

        if (!connectedList.isEmpty()) {
            listItems.add(new ListItem("🔗 CONNECTED PEERS (" + connectedList.size() + ")"));
            for (PeerItem item : connectedList) {
                listItems.add(new ListItem(item));
            }
        }

        if (!requestsList.isEmpty()) {
            listItems.add(new ListItem("🤝 INCOMING REQUESTS (" + requestsList.size() + ")"));
            for (PeerItem item : requestsList) {
                listItems.add(new ListItem(item));
            }
        }

        if (!newDiscoveredList.isEmpty()) {
            listItems.add(new ListItem("📡 NEW DISCOVERED DEVICES (" + newDiscoveredList.size() + ")"));
            for (PeerItem item : newDiscoveredList) {
                listItems.add(new ListItem(item));
            }
        }

        if (listItems.isEmpty()) {
            b.emptyState.setVisibility(View.VISIBLE);
            b.emptyState.setText("No nearby devices found.\nEnsure Bluetooth & Location Services are active on both devices.");
            b.nearbyList.setVisibility(View.GONE);
        } else {
            b.emptyState.setVisibility(View.GONE);
            b.nearbyList.setVisibility(View.VISIBLE);
        }

        adapter.notifyDataSetChanged();
    }

    /** The name, plus a short ID snippet only when someone else nearby has the same name. */
    @SafeVarargs
    private static String label(PeerInfo peer, java.util.Collection<PeerInfo>... groups) {
        Set<String> sameName = new HashSet<>();
        for (java.util.Collection<PeerInfo> group : groups) {
            for (PeerInfo other : group) {
                if (other.name.equalsIgnoreCase(peer.name)) sameName.add(other.id);
            }
        }
        return sameName.size() > 1 ? peer.name + " (" + peer.shortId() + ")" : peer.name;
    }

    @Override
    public void onConnectionRequested(String endpointId, String peerId, String peerName) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                incomingRequests.put(endpointId, new PeerInfo(peerId, peerName));
                refreshPeerList();
            });
        }
    }

    @Override
    public void onPeerDiscovered(String endpointId, String peerId, String peerName) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(this::refreshPeerList);
        }
    }

    @Override
    public void onPeerProfileUpdated(String peerId) {
        if (getActivity() != null) getActivity().runOnUiThread(this::refreshPeerList);
    }

    @Override
    public void onPeerConnected(String endpointId, String peerId, String peerName) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                incomingRequests.remove(endpointId);
                refreshPeerList();
                Toast.makeText(getContext(), "Connected to " + peerName + "! Opening chat...", Toast.LENGTH_SHORT).show();
                Intent intent = new Intent(getContext(), ChatActivity.class);
                intent.putExtra("EXTRA_PEER_ID", peerId);
                intent.putExtra("EXTRA_PEER_NAME", peerName);
                startActivity(intent);
            });
        }
    }

    @Override
    public void onPeerDisconnected(String endpointId) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                incomingRequests.remove(endpointId);
                refreshPeerList();
            });
        }
    }

    @Override
    public void onMessageReceived(String endpointId, String peerId, String peerName, String messageText) {}

    @Override
    public void onMeshError(String errorMsg) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                if (b != null && listItems.isEmpty()) {
                    b.emptyState.setVisibility(View.VISIBLE);
                    b.emptyState.setText(errorMsg + "\nPlease check Location Services & Bluetooth on both devices.");
                }
            });
        }
    }

    interface OnPeerActionListener {
        void onPeerClick(PeerItem item);
        void onPeerDecline(PeerItem item);
    }

    static class SectionedPeerAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<ListItem> items;
        private final OnPeerActionListener listener;

        SectionedPeerAdapter(List<ListItem> items, OnPeerActionListener listener) {
            this.items = items;
            this.listener = listener;
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == ListItem.TYPE_HEADER) {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.row_nearby_header, parent, false);
                return new HeaderViewHolder(view);
            } else {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.row_nearby_peer, parent, false);
                return new ItemViewHolder(view);
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ListItem listItem = items.get(position);
            if (listItem.type == ListItem.TYPE_HEADER) {
                HeaderViewHolder headerHolder = (HeaderViewHolder) holder;
                headerHolder.headerTitle.setText(listItem.headerTitle);
            } else {
                ItemViewHolder itemHolder = (ItemViewHolder) holder;
                PeerItem item = listItem.peerItem;
                if (item == null) return;

                itemHolder.peerName.setText(item.label);
                if (item.name != null && !item.name.isEmpty()) {
                    itemHolder.peerAvatar.setText(item.name.substring(0, 1).toUpperCase());
                } else {
                    itemHolder.peerAvatar.setText("U");
                }
                // Reset first: a recycled row may still hold another peer's photo.
                itemHolder.peerAvatar.setBackgroundResource(R.drawable.bg_gradient);
                AvatarStore.apply(itemHolder.peerAvatar, item.peerId);

                if (itemHolder.signalText != null) {
                    if (item.isConnected) {
                        itemHolder.signalText.setText("📶 Strong (~10m)");
                        itemHolder.signalText.setTextColor(0xFF10B981);
                    } else if (item.isIncomingRequest) {
                        itemHolder.signalText.setText("📶 Medium (~25m)");
                        itemHolder.signalText.setTextColor(0xFFF59E0B);
                    } else {
                        itemHolder.signalText.setText("📶 Nearby (~50m)");
                        itemHolder.signalText.setTextColor(0xFF94A3B8);
                    }
                }

                if (item.isConnected) {
                    itemHolder.peerStatus.setText("🟢 Connected");
                    itemHolder.peerStatus.setTextColor(0xFF10B981);
                    itemHolder.declineButton.setVisibility(View.GONE);
                    itemHolder.actionButton.setText("Open Chat");
                    itemHolder.actionButton.setBackgroundColor(0xFF10B981);
                } else if (item.isIncomingRequest) {
                    itemHolder.peerStatus.setText("🤝 Connection Requested");
                    itemHolder.peerStatus.setTextColor(0xFFF59E0B);
                    itemHolder.declineButton.setVisibility(View.VISIBLE);
                    itemHolder.actionButton.setText("Accept");
                    itemHolder.actionButton.setBackgroundColor(0xFF10B981);
                } else if ("Request Sent (Pending...)".equalsIgnoreCase(item.status)) {
                    itemHolder.peerStatus.setText("⏳ Request Pending...");
                    itemHolder.peerStatus.setTextColor(0xFFF59E0B);
                    itemHolder.declineButton.setVisibility(View.GONE);
                    itemHolder.actionButton.setText("Pending");
                    itemHolder.actionButton.setBackgroundColor(0xFF475569);
                } else {
                    itemHolder.peerStatus.setText("📡 Discovered Nearby");
                    itemHolder.peerStatus.setTextColor(0xFF94A3B8);
                    itemHolder.declineButton.setVisibility(View.GONE);
                    itemHolder.actionButton.setText("Send Request");
                    itemHolder.actionButton.setBackgroundColor(0xFF059669);
                }

                itemHolder.itemView.setOnClickListener(v -> listener.onPeerClick(item));
                itemHolder.actionButton.setOnClickListener(v -> listener.onPeerClick(item));
                itemHolder.declineButton.setOnClickListener(v -> listener.onPeerDecline(item));
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class HeaderViewHolder extends RecyclerView.ViewHolder {
            TextView headerTitle;

            HeaderViewHolder(View itemView) {
                super(itemView);
                headerTitle = itemView.findViewById(R.id.headerTitle);
            }
        }

        static class ItemViewHolder extends RecyclerView.ViewHolder {
            TextView peerAvatar, peerName, peerStatus, signalText;
            MaterialButton actionButton, declineButton;

            ItemViewHolder(View itemView) {
                super(itemView);
                peerAvatar = itemView.findViewById(R.id.peerAvatar);
                peerName = itemView.findViewById(R.id.peerName);
                peerStatus = itemView.findViewById(R.id.peerStatus);
                signalText = itemView.findViewById(R.id.signalText);
                actionButton = itemView.findViewById(R.id.actionButton);
                declineButton = itemView.findViewById(R.id.declineButton);
            }
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
