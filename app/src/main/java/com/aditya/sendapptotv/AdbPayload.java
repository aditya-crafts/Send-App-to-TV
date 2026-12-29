package com.aditya.sendapptotv;

/** Negotiated classic ADB packet limits, retaining version-1 compatibility. */
final class AdbPayload {
    static final int LEGACY_VERSION=0x01000000, MODERN_VERSION=0x01000001;
    static final int LEGACY_MAX=4096, MAX=1024*1024, SYNC_MAX=64*1024;
    static int limit(int peerVersion,int peerMax) throws java.io.IOException {
        if(peerVersion<LEGACY_VERSION||peerMax<=0)throw new java.io.IOException("Invalid ADB connection parameters.");
        return Math.min(peerMax,peerVersion>=MODERN_VERSION?MAX:LEGACY_MAX);
    }
    // A SYNC DATA record contains an 8-byte header. Avoid a second tiny packet on old peers.
    static int syncChunk(int limit){return Math.max(1,Math.min(SYNC_MAX,limit-8));}
    private AdbPayload(){}
}
