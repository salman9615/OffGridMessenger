package com.example.offgridmessenger.ui.fragments;

import com.example.offgridmessenger.util.Session;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.databinding.FragmentDashboardBinding;
import com.example.offgridmessenger.ui.HomeActivity;

/** Home dashboard: user information, module cards in a GridLayout and a Logout option. */
public class DashboardFragment extends Fragment {
    private FragmentDashboardBinding b;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        b = FragmentDashboardBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        SharedPreferences prefs = requireContext().getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
        String fullName = prefs.getString("fullName", "User");
        String username = Session.username(requireContext(), "user");
        String email = prefs.getString("email", "");

        b.dashHello.setText(getString(R.string.dashboard_hello, fullName));
        b.dashName.setText(fullName);
        b.dashUsername.setText("@" + username);
        if (email == null || email.isEmpty()) {
            b.dashEmail.setVisibility(View.GONE);
        } else {
            b.dashEmail.setText(email);
        }

        b.cardChats.setOnClickListener(v -> openTab(HomeActivity.TAB_CHATS));
        b.cardNearby.setOnClickListener(v -> openTab(HomeActivity.TAB_NEARBY));
        b.cardProfile.setOnClickListener(v -> openTab(HomeActivity.TAB_PROFILE));
        b.cardAbout.setOnClickListener(v -> {
            if (getActivity() instanceof HomeActivity) ((HomeActivity) getActivity()).showAboutDialog();
        });
        b.dashLogout.setOnClickListener(v -> {
            if (getActivity() instanceof HomeActivity) ((HomeActivity) getActivity()).logout();
        });
    }

    private void openTab(int index) {
        if (getActivity() instanceof HomeActivity) ((HomeActivity) getActivity()).openTab(index);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
