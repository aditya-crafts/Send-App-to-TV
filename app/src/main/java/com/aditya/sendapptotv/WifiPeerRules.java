package com.aditya.sendapptotv;

/** Numeric address checks kept separate for non-Android tests. */
final class WifiPeerRules {
    static boolean allowed(String own,String peer,int prefix) {
        try {
            String a=new Endpoint(own,"40818").ip,b=new Endpoint(peer,"40818").ip;
            if(prefix<1||prefix>31||a.equals(b)||!LanProbe.sameSubnet(a,b,prefix)) return false;
            if(prefix==31) return true;
            long hostMask=(1L<<(32-prefix))-1;
            long address=0;
            for(String octet:b.split("\\.")) address=(address<<8)|Integer.parseInt(octet);
            long bits=address&hostMask;
            return bits!=0&&bits!=hostMask;
        } catch(RuntimeException ignored) { return false; }
    }
    static String name(String raw) {
        String name=raw==null?"":raw.replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").trim();
        if(name.length()>90) name=name.substring(0,90);
        return name.isEmpty()?"Wi-Fi receiver":name;
    }
    private WifiPeerRules() {}
}
