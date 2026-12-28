/*
 * Copyright (c) 2012-2016 Arne Schwabe
 * Distributed under the GNU GPL v2 with additional terms. For full terms see the file doc/LICENSE.txt
 */

package de.blinkt.openvpn.fragments;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import java.util.Date;

import de.blinkt.openvpn.R;
import de.blinkt.openvpn.VpnProfile;
import de.blinkt.openvpn.core.ProfileManager;


public class ShowProfileHistory extends Fragment {
    private String configtext;
    private TextView mConfigView;
    private ImageButton mfabButton;

    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.viewconfig, container, false);
        mConfigView = v.findViewById(R.id.configview);
		return v;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }


    @Override
    public void onResume() {
        super.onResume();

        populateConfigText();
    }

    private void populateConfigText() {
        String profileUUID = requireArguments().getString(requireActivity().getPackageName() + ".profileUUID");
        final VpnProfile vp = ProfileManager.get(getActivity(), profileUUID);

        // Run in own Thread since Keystore does not like to be queried from the main thread

        StringBuilder changeLogBuilder = new StringBuilder();

        for (VpnProfile.ChangeLogEntry entry : vp.changesLog) {
            Date stamp = new Date(System.currentTimeMillis());
            changeLogBuilder.append(stamp.toString()).append(": ").append(entry.message);
            changeLogBuilder.append('\n');
        }

        mConfigView.setText(changeLogBuilder.toString());

    }
}
