package com.aditya.sendapptotv.remote;
public final class KeyboardPolicyTest {
    @org.junit.Test public void originalChecks() { main(new String[0]); }
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args){
        for(int code=0;code<300;code++)
            check(KeyboardPolicy.isTextKey(code)==(code==62||code==66||code==67),"keyboard-only key whitelist "+code);
        check(!KeyboardPolicy.canType(false,true,true),"no disconnected input");
        check(!KeyboardPolicy.canType(true,false,true),"connected but no open TV editor: disabled");
        check(KeyboardPolicy.canType(true,true,true),"live typing available");
        check(!KeyboardPolicy.canType(true,false,false),"unsupported TV text entry");
        check(!KeyboardPolicy.canType(true,true,false),"focused but no supported IME");
        ImeField active=new ImeField(8,9,1,42,5,true,true,"",0,0);
        ImeField closed=new ImeField(9,10,1,0,0,false,false,"",0,0);
        ImeField replacement=new ImeField(10,11,2,43,6,true,true,"",0,0);
        check(KeyboardPolicy.canSend(true,true,active,8),"same focused editor");
        check(!KeyboardPolicy.canSend(true,true,closed,8),"closing cancels pending commands");
        check(!KeyboardPolicy.canSend(true,true,replacement,8),"new field rejects stale commands");
        check(!KeyboardPolicy.canSend(false,true,active,8),"disconnection drops pending commands");
        check(KeyboardPolicy.launchConnection(true,false,false,true,false,false),"existing paired shortcut");
        check(KeyboardPolicy.launchConnection(false,true,true,true,false,false),"opt-in reconnect");
        check(!KeyboardPolicy.launchConnection(false,true,false,true,false,false),"no automatic connection by default");
        check(!KeyboardPolicy.launchConnection(true,true,true,false,false,false),"never connect unpaired automatically");
        check(!KeyboardPolicy.launchConnection(true,true,true,true,true,false),"no locked reconnect");
        check(!KeyboardPolicy.launchConnection(true,true,true,true,false,true),"no overlapping connection");
        System.out.println("PASS: keyboard-only command whitelist, text availability, paired launch and reconnect policy.");
    }
}
