package com.aditya.sendapptotv.remote;

public final class LiveEditorTest {
    @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
    static void check(boolean pass,String msg){if(!pass)throw new AssertionError(msg);}
    static byte[] status(int counter,String value,int start,int end){
        return Wire.b().number(1,counter).string(2,value).number(3,start).number(4,end).build();
    }
    static byte[] focus(int id,int counter,String text,int type){
        return Wire.one(20,Wire.b().data(1,Wire.b().number(1,id).number(2,type).string(12,"test.tv").build())
            .data(2,status(counter,text,text.length(),text.length())).build());
    }
    static byte[] echo(int counter,String text){
        return Wire.one(22,Wire.b().data(2,status(counter,text,text.length(),text.length())).build());
    }
    static void edit(TvProtocol.State s,LiveEditor.Edit e,int counter,int start,int end,String insert)throws Exception{
        byte[] packet=s.liveEdit(e);check(packet!=null,"live packet created");
        Wire.Msg msg=Wire.parse(packet).msg(21),item=msg.msg(3).msg(2);
        check(msg.number(1)==42&&msg.number(2)==counter,"current editor and counter");
        check(item.number(1)==start&&item.number(2)==end&&item.string(3).equals(insert),"range and replacement");
    }
    public static void main(String[] args)throws Exception{
        TvProtocol.State state=new TvProtocol.State();state.features=TvProtocol.SUPPORTED;
        LiveEditor editor=new LiveEditor();
        check(!KeyboardPolicy.canSend(true,true,state.ime,0),"connected without focus stays disabled");
        state.handle(Wire.one(21,Wire.b().number(1,1).number(2,0).build()));
        check(!state.ime.focused&&state.type("unsolicited",state.ime.epoch)==null,"edit acknowledgement cannot enable input");
        state.handle(focus(42,9,"",1));editor.accept(state.ime);
        check(editor.live()&&state.ime.focused&&state.ime.show==1,"new text field auto-open");
        check(KeyboardPolicy.canSend(true,true,state.ime,state.ime.epoch),"focused TV editor enables input");
        editor.change("h");LiveEditor.Edit one=editor.next();edit(state,one,9,0,0,"h");
        editor.change("hello");check(editor.next()==null,"single outstanding edit");
        state.handle(echo(10,"h"));editor.accept(state.ime);
        check(editor.desired.equals("hello"),"late echo preserves local typing");
        LiveEditor.Edit two=editor.next();edit(state,two,10,1,1,"ello");
        state.handle(echo(11,"hello"));editor.accept(state.ime);check(!editor.busy(),"confirmed text");
        editor.change("he😀lo");LiveEditor.Edit emoji=editor.next();edit(state,emoji,11,2,3,"😀");
        state.handle(echo(12,"he😀lo"));editor.accept(state.ime);
        editor.change("helo");LiveEditor.Edit deletion=editor.next();edit(state,deletion,12,2,4,"");
        state.handle(echo(13,"helo"));editor.accept(state.ime);
        editor.change("");LiveEditor.Edit clear=editor.next();edit(state,clear,13,0,4,"");
        state.handle(echo(14,""));editor.accept(state.ime);
        check(!editor.busy()&&state.ime.show==1,"echo does not reopen keyboard");
        editor.change("paste\nनमस्ते");LiveEditor.Edit paste=editor.next();edit(state,paste,14,0,0,"paste\nनमस्ते");
        state.handle(echo(15,"other TV input"));editor.accept(state.ime);
        check(!editor.live()&&editor.blocked&&editor.next()==null,"conflict stops rather than replay");
        state.handle(focus(43,16,"",1));editor.accept(state.ime);
        check(editor.live()&&state.ime.show==2,"new field restores live and opens again");
        check(state.liveEdit(paste)==null,"old editor cannot receive queued paste");
        editor.change("a");LiveEditor.Edit timeout=editor.next();editor.timeout(timeout);
        check(editor.blocked&&!editor.live()&&editor.next()==null,"timeout stops blind retries");
        state.handle(focus(44,17,"secret",0x81));editor.accept(state.ime);
        check(!editor.live()&&state.ime.value.isEmpty(),"never mirror known password field");
        state.handle(focus(45,18,"x",1));editor.accept(state.ime);
        editor.change("xy");LiveEditor.Edit reset=editor.next();
        state.handle(Wire.one(24,Wire.EMPTY));editor.accept(state.ime);
        check(!editor.live()&&state.liveEdit(reset)==null,"external reset invalidates pending edits");
        state.handle(echo(19,"new"));editor.accept(state.ime);check(editor.live()&&editor.desired.equals("new"),"fresh baseline resumes");
        state.handle(Wire.one(20,Wire.b().data(1,Wire.b().number(2,0).string(12,"test.tv").build()).build()));
        editor.accept(state.ime);check(!editor.live()&&!state.ime.focused&&editor.desired.isEmpty(),"focus leaves editor");
        check(state.type("stale",reset.epoch)==null,"manual send after focus loss dropped");
        state.handle(Wire.one(21,Wire.b().number(1,1).number(2,1).build()));
        check(!state.ime.focused,"late batch acknowledgment cannot reopen after close");
        // Range diff must never split a UTF-16 surrogate pair, including a shared high surrogate.
        state.handle(focus(42,20,"😀",1));editor.accept(state.ime);editor.change("😁");
        LiveEditor.Edit replace=editor.next();edit(state,replace,20,0,2,"😁");
        System.out.println("PASS: IME focus/auto-show generation, live append, coalescing, echo, range replace, emoji, deletion, clear, paste, conflict, timeout, password handling, reset and focus loss.");
    }
}
