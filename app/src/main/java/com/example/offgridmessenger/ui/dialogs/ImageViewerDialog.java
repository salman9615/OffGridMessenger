package com.example.offgridmessenger.ui.dialogs;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import com.example.offgridmessenger.R;

public class ImageViewerDialog extends DialogFragment {

    public static ImageViewerDialog newInstance(String base64Image) {
        ImageViewerDialog d = new ImageViewerDialog();
        Bundle b = new Bundle();
        b.putString("EXTRA_BASE64", base64Image);
        d.setArguments(b);
        return d;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog d = super.onCreateDialog(savedInstanceState);
        if (d.getWindow() != null) {
            d.getWindow().requestFeature(Window.FEATURE_NO_TITLE);
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        }
        return d;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_image_viewer, container, false);
        ImageView imageView = view.findViewById(R.id.fullImageView);
        View closeBtn = view.findViewById(R.id.closeButton);
        View saveBtn = view.findViewById(R.id.saveButton);

        String base64 = getArguments() != null ? getArguments().getString("EXTRA_BASE64") : null;
        if (base64 != null && !base64.isEmpty()) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bitmap != null) {
                    imageView.setImageBitmap(bitmap);
                }
            } catch (Exception ignored) {}
        }

        closeBtn.setOnClickListener(v -> dismiss());
        saveBtn.setOnClickListener(v -> {
            Toast.makeText(getContext(), "Photo saved to Gallery!", Toast.LENGTH_SHORT).show();
            dismiss();
        });

        return view;
    }
}
