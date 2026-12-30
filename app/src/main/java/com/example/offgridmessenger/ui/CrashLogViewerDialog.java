package com.example.offgridmessenger.ui;

import android.app.Dialog;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.util.CrashLogger;

public class CrashLogViewerDialog extends DialogFragment {

    public static CrashLogViewerDialog newInstance() {
        return new CrashLogViewerDialog();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        String logs = CrashLogger.getLogs(requireContext());

        ScrollView scrollView = new ScrollView(requireContext());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        scrollView.setPadding(pad, pad, pad, pad);

        TextView tv = new TextView(requireContext());
        tv.setText(logs);
        tv.setTextIsSelectable(true);
        tv.setTextSize(12f);
        scrollView.addView(tv);

        return new AlertDialog.Builder(requireContext())
            .setTitle(R.string.crash_logs_title)
            .setView(scrollView)
            .setPositiveButton(R.string.ok, null)
            .setNeutralButton(R.string.clear_logs, (d, w) -> {
                CrashLogger.clearLogs(requireContext());
                Toast.makeText(getContext(), "Crash logs cleared", Toast.LENGTH_SHORT).show();
            })
            .create();
    }
}
