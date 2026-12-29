package com.aditya.sendapptotv;
final class Endpoint {
    final String ip; final int port;
    Endpoint(String address, String rawPort) {
        String[] parts=address.trim().split("\\.",-1);
        if(parts.length!=4) throw new IllegalArgumentException("Enter a numeric IPv4 address.");
        StringBuilder normalized=new StringBuilder();
        for(String part:parts) {
            if(!part.matches("[0-9]{1,3}")||Integer.parseInt(part)>255) throw new IllegalArgumentException("Invalid IPv4 address.");
            if(normalized.length()>0) normalized.append('.');
            normalized.append(Integer.parseInt(part));
        }
        ip=normalized.toString();
        try {port=Integer.parseInt(rawPort.trim());} catch(NumberFormatException e){throw new IllegalArgumentException("Invalid port.");}
        if(port<1||port>65535)throw new IllegalArgumentException("Invalid port.");
    }
    public String toString(){return ip+":"+port;}
}
