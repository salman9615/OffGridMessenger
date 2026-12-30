package com.example.offgridmessenger.ui.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.util.CryptoUtils;
import com.example.offgridmessenger.util.Identity;
import com.example.offgridmessenger.util.QrCodeUtils;

public class QrIdentityDialog extends DialogFragment {

    public static QrIdentityDialog newInstance() {
        return new QrIdentityDialog();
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
        View view = inflater.inflate(R.layout.dialog_qr_identity, container, false);
        ImageView qrCodeImage = view.findViewById(R.id.qrCodeImage);
        TextView qrNameText = view.findViewById(R.id.qrNameText);
        View closeBtn = view.findViewById(R.id.closeButton);
        View scanQrBtn = view.findViewById(R.id.scanQrButton);

        if (getContext() != null) {
            SharedPreferences prefs = requireContext().getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
            String fullName = prefs.getString("fullName", "OffGrid User");
            qrNameText.setText(fullName);

            String myUserId = Identity.userId(requireContext());
            String myPubKey = CryptoUtils.getLocalPublicKeyBase64(requireContext());
            String qrData = "OFFGRID:" + myUserId + "|" + fullName + "|" + myPubKey;
            Bitmap qrBitmap = QrCodeUtils.generateQrCode(qrData, 300, 300);
            if (qrBitmap != null) {
                qrCodeImage.setImageBitmap(qrBitmap);
            }
        }

        closeBtn.setOnClickListener(v -> dismiss());
        scanQrBtn.setOnClickListener(v -> showScanDialog());

        return view;
    }

    private void showScanDialog() {
        if (getContext() == null) return;
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText input = new EditText(requireContext());
        input.setHint("Paste or enter friend's QR payload...");
        box.addView(input);

        new AlertDialog.Builder(requireContext())
            .setTitle("Scan / Add Friend's Identity")
            .setMessage("Enter your friend's QR payload to instantly pair and verify public key.")
            .setView(box)
            .setPositiveButton("Pair & Trust", (d, w) -> {
                String payload = input.getText().toString().trim();
                if (payload.startsWith("OFFGRID:")) {
                    payload = payload.substring(8);
                }
                String[] parts = payload.split("\\|");
                if (parts.length >= 2) {
                    String pId = parts[0];
                    String pName = parts[1];
                    MeshManager.getInstance(requireContext()).addPairedPeer(pId);
                    if (parts.length >= 3) {
                        CryptoUtils.savePeerPublicKey(requireContext(), pId, parts[2]);
                    }
                    Toast.makeText(getContext(), "Successfully paired with " + pName + "!", Toast.LENGTH_SHORT).show();
                    dismiss();
                } else {
                    Toast.makeText(getContext(), "Invalid QR identity format", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }
}
