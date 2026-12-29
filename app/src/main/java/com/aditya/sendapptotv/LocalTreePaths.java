package com.aditya.sendapptotv;

import java.io.File;
import java.io.IOException;
import java.util.Map;

/** Convert only known local external-storage document IDs to mounted paths. */
final class LocalTreePaths {
    static File resolve(String documentId,Map<String,File> volumes)throws IOException{
        int colon=documentId==null?-1:documentId.indexOf(':');
        if(colon<1)throw new IOException("Choose a local storage folder.");
        String volume=documentId.substring(0,colon), relative=documentId.substring(colon+1);
        File root=volumes.get(volume);
        if(root==null)throw new IOException("The selected storage volume is unavailable.");
        if(!relative.isEmpty())for(String part:relative.split("/",-1)){
            if(part.isEmpty()||part.equals(".")||part.equals("..")||part.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*"))
                throw new IOException("Invalid folder path.");
        }
        File candidate=new File(root,relative);
        if(!FileBrowserRules.allowed(root,candidate))throw new IOException("Choose a public shared-storage folder.");
        return candidate.getCanonicalFile();
    }
    private LocalTreePaths(){}
}
