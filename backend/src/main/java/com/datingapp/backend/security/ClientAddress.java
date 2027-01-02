package com.datingapp.backend.security;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;

/** The address that per-IP limits count. One IPv6 customer owns at least a whole /64, so only that part counts. */
public final class ClientAddress {

    private ClientAddress(){}

    public static String key(String remoteAddress){
        if (remoteAddress == null || remoteAddress.indexOf(':') < 0){
            return String.valueOf(remoteAddress);
        }
        try {
            // A literal address: nothing is looked up. An IPv4-mapped one comes back as IPv4.
            InetAddress address = InetAddress.getByName(remoteAddress);
            return address instanceof Inet6Address ? HexFormat.of().formatHex(address.getAddress(), 0, 8) + "::/64" : address.getHostAddress();
        } catch (UnknownHostException e){
            return remoteAddress;
        }
    }
}
