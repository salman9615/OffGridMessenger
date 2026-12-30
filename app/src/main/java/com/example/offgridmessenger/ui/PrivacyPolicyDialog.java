package com.example.offgridmessenger.ui;

import android.app.Dialog;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import com.example.offgridmessenger.R;

public class PrivacyPolicyDialog extends DialogFragment {

    public static PrivacyPolicyDialog newInstance() {
        return new PrivacyPolicyDialog();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        return new AlertDialog.Builder(requireContext())
            .setTitle(R.string.privacy_policy_title)
            .setMessage(R.string.privacy_policy_msg)
            .setPositiveButton(R.string.ok, null)
            .create();
    }
}
