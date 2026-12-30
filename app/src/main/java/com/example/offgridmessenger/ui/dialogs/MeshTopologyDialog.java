package com.example.offgridmessenger.ui.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.mesh.PeerInfo;
import java.util.Map;

public class MeshTopologyDialog extends DialogFragment {

    public static MeshTopologyDialog newInstance() {
        return new MeshTopologyDialog();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog d = super.onCreateDialog(savedInstanceState);
        if (d.getWindow() != null) {
            d.getWindow().requestFeature(Window.FEATURE_NO_TITLE);
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        return d;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_mesh_topology, container, false);
        TextView topologyText = view.findViewById(R.id.topologyText);
        View closeBtn = view.findViewById(R.id.closeButton);

        if (getContext() != null) {
            MeshManager mm = MeshManager.getInstance(requireContext());
            Map<String, PeerInfo> connected = mm.getConnectedPeers();
            Map<String, PeerInfo> discovered = mm.getDiscoveredPeers();

            StringBuilder sb = new StringBuilder();
            sb.append("📱 [YOU] (Central Node)\n");
            if (connected.isEmpty()) {
                sb.append("   └─ ❌ No Direct Connected Nodes\n");
            } else {
                for (PeerInfo p : connected.values()) {
                    sb.append("   ├─ 🟢 ").append(p.name).append(" (Direct Link • 1 Hop)\n");
                }
            }

            if (!discovered.isEmpty()) {
                sb.append("\n📡 Nearby Scanning Devices:\n");
                for (PeerInfo p : discovered.values()) {
                    if (!connected.containsKey(p.id)) {
                        sb.append("   └─ 🟡 ").append(p.name).append(" (Discovered • Multi-Hop Ready)\n");
                    }
                }
            }

            topologyText.setText(sb.toString());
        }

        closeBtn.setOnClickListener(v -> dismiss());
        return view;
    }
}
