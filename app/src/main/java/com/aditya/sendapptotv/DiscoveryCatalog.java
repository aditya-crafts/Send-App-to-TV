package com.aditya.sendapptotv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Joins advertised names to confirmed ADB endpoints by exact IP, never by discovery order. */
final class DiscoveryCatalog {
    private final Map<String, Endpoint> verified = new LinkedHashMap<>();
    private final Map<String, DeviceNames.Candidate> names = new LinkedHashMap<>();
    private final Map<String, String> ids = new LinkedHashMap<>();

    void confirm(Endpoint endpoint, String model) {
        verified.put(endpoint.toString(), endpoint);
        advertise(endpoint.ip, model, DeviceNames.ADB_BANNER);
    }

    void advertise(String ip, String name, int priority) {
        DeviceNames.Candidate chosen = DeviceNames.prefer(names.get(ip), name, priority);
        if (chosen != null) names.put(ip, chosen);
    }

    void identify(Endpoint endpoint, String service) {
        String id = DeviceNames.adbId(service);
        if (!id.isEmpty()) ids.put(endpoint.toString(), id);
        advertise(endpoint.ip, service, DeviceNames.ADB_NAME);
    }

    String name(Endpoint endpoint) {
        DeviceNames.Candidate candidate = names.get(endpoint.ip);
        return candidate == null ? "" : candidate.name;
    }

    String identity(Endpoint endpoint) {
        String id = ids.get(endpoint.toString());
        return id == null ? "" : id;
    }

    List<Endpoint> at(String ip) {
        List<Endpoint> entries = new ArrayList<>();
        for (Endpoint endpoint : verified.values()) if (endpoint.ip.equals(ip)) entries.add(endpoint);
        return entries;
    }

    boolean verified(String ip) { return !at(ip).isEmpty(); }

    boolean hasStrongName(String ip) {
        DeviceNames.Candidate candidate = names.get(ip);
        return candidate != null && candidate.score >= DeviceNames.DIAL;
    }
}
