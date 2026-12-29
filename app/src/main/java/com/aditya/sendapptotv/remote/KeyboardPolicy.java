package com.aditya.sendapptotv.remote;
final class KeyboardPolicy {
    static boolean isTextKey(int key){return key==62||key==66||key==67;}
    // A connected TV with IME support is not necessarily editing text.
    static boolean canType(boolean connected,boolean focused,boolean ime){return connected&&focused&&ime;}
    static boolean canSend(boolean connected,boolean ime,ImeField current,long expectedEpoch){
        return current!=null&&canType(connected,current.focused,ime)&&current.epoch==expectedEpoch;
    }
    static boolean launchConnection(boolean shortcut,boolean initial,boolean reconnectEnabled,boolean paired,boolean locked,boolean busy){
        return paired&&!locked&&!busy&&(shortcut||(initial&&reconnectEnabled));
    }
}
