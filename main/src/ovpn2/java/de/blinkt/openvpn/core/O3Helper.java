/*
 * Copyright (c) 2012-2026 Arne Schwabe
 * Distributed under the GNU GPL v2 with additional terms. For full terms see the file doc/LICENSE.txt
 */

package de.blinkt.openvpn.core;

import de.blinkt.openvpn.VpnProfile;

public class O3Helper {

    static public OpenVPNManagement instantiateOpenVPN3Core(OpenVPNService service, VpnProfile profile) {
        throw new RuntimeException("OpenVPN 3 core not available in this build");
    }

}
