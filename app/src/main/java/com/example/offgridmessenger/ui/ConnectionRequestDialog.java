package com.example.offgridmessenger.ui;

import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import com.example.offgridmessenger.databinding.ActivityConnectionDialogBinding;

public class ConnectionRequestDialog extends DialogFragment {

    public static ConnectionRequestDialog newInstance(String peerId, String peerName) {
        ConnectionRequestDialog dialog = new ConnectionRequestDialog();
        Bundle args = new Bundle();
        args.putString("peerId", peerId);
        args.putString("peerName", peerName);
        dialog.setArguments(args);
        return dialog;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle s) {
        ActivityConnectionDialogBinding b = ActivityConnectionDialogBinding.inflate(LayoutInflater.from(getContext()));
        Dialog d = new Dialog(requireContext());
        d.setContentView(b.getRoot());

        String peerName = getArguments() != null ? getArguments().getString("peerName", "Peer") : "Peer";
        String peerId = getArguments() != null ? getArguments().getString("peerId", "") : "";

        b.acceptButton.setOnClickListener(v -> {
            Toast.makeText(getContext(), "Connection accepted with " + peerName, Toast.LENGTH_SHORT).show();
            dismiss();
            Intent intent = new Intent(getContext(), ChatActivity.class);
            intent.putExtra("EXTRA_PEER_ID", peerId);
            intent.putExtra("EXTRA_PEER_NAME", peerName);
            startActivity(intent);
        });

        b.rejectButton.setOnClickListener(v -> {
            Toast.makeText(getContext(), "Request rejected", Toast.LENGTH_SHORT).show();
            dismiss();
        });

        return d;
    }
}
