package com.aditya.sendapptotv.remote;

import java.io.*;
import java.math.BigInteger;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Locale;

/** Interoperable Android TV Remote Service v2 pairing and remote messages. */
final class TvProtocol {
    static final int PING=1, KEY=2, IME=4, POWER=32, VOLUME=64, SUPPORTED=PING|KEY|IME|POWER|VOLUME;
    static byte[] envelope(int field,byte[] data){return Wire.b().number(1,2).number(2,200).data(field,data).build();}
    static byte[] request(){return envelope(10,Wire.b().string(1,"atvremote").string(2,"Send App to TV").build());}
    static byte[] encoding(){return Wire.b().number(1,3).number(2,6).build();}
    static byte[] options(){return envelope(20,Wire.b().data(1,encoding()).number(3,1).build());}
    static byte[] configuration(){return envelope(30,Wire.b().data(1,encoding()).number(2,1).build());}
    static Wire.Msg expect(InputStream in,int field)throws IOException{
        Wire.Msg m=Wire.parse(Wire.readFrame(in));
        if(m.number(2)!=200)throw new IOException("Pairing rejected (status "+m.number(2)+")");
        if(!m.has(field))throw new IOException("Unexpected pairing response");
        return m.msg(field);
    }
    static final class InvalidPin extends Exception {private static final long serialVersionUID=1L;InvalidPin(String s){super(s);}}
    static byte[] secret(RSAPublicKey phone,RSAPublicKey tv,String code)throws GeneralSecurityException,InvalidPin{
        String c=code.trim().toUpperCase(Locale.ROOT);
        if(!c.matches("[0-9A-F]{6}"))throw new InvalidPin("Enter the six hexadecimal characters shown on the TV.");
        byte[] nonce={(byte)Integer.parseInt(c.substring(2,4),16),(byte)Integer.parseInt(c.substring(4,6),16)};
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        hash.update(unsigned(phone.getModulus()));hash.update(unsigned(phone.getPublicExponent()));
        hash.update(unsigned(tv.getModulus()));hash.update(unsigned(tv.getPublicExponent()));hash.update(nonce);
        byte[] secret=hash.digest();
        if((secret[0]&255)!=Integer.parseInt(c.substring(0,2),16))throw new InvalidPin("Code does not match. Check the TV and try again.");
        return secret;
    }
    private static byte[] unsigned(BigInteger n){byte[] bytes=n.toByteArray();return bytes.length>1&&bytes[0]==0?Arrays.copyOfRange(bytes,1,bytes.length):bytes;}
    static byte[] key(int code,int direction){return Wire.one(10,Wire.b().number(1,code).number(2,direction).build());}
    static byte[] replace(int field,int counter,int start,int end,String text){
        byte[] value=Wire.b().number(1,start).number(2,end).string(3,text).build();
        byte[] edit=Wire.b().number(1,1).data(2,value).build();
        return Wire.one(21,Wire.b().number(1,field).number(2,counter).data(3,edit).build());
    }
    static byte[] text(int field,int counter,String text){
        return replace(field,counter,text.length(),text.length(),text);
    }
    static final class State {
        private int fieldId=0,textCounter=0;
        private boolean hasField=false,hasCounter=false,privateEditor=false;
        private long imeEpoch=0,imeRevision=0,imeShow=0;
        private String editorPackage="";
        volatile ImeField ime=ImeField.empty();
        private void closeIme(){
            if(focused||ime.usable){imeEpoch++;imeRevision++;}
            focused=false;fieldId=0;textCounter=0;hasField=false;hasCounter=false;privateEditor=false;
            ime=new ImeField(imeEpoch,imeRevision,imeShow,0,0,false,false,"",0,0);
        }
        private void updateIme(Wire.Msg status,boolean newField,boolean show)throws IOException{
            if(newField||!focused){imeEpoch++;if(show||!focused)imeShow++;}
            else if(show)imeShow++;
            focused=true;textCounter=(int)status.number(1);hasCounter=status.hasNumber(1);
            String raw=status.string(2);
            long a=status.number(3),b=status.number(4);
            boolean valid=hasField&&fieldId!=0&&!privateEditor&&a>=0&&b>=0&&a<=raw.length()&&b<=raw.length()
                &&ImeField.valid(raw,(int)a,(int)b);
            ime=new ImeField(imeEpoch,++imeRevision,imeShow,fieldId,textCounter,true,valid,valid?raw:"",valid?(int)a:0,valid?(int)b:0);
        }
        volatile int features=0;
        volatile boolean active=false,focused=false;
        volatile String name="Android TV";
        synchronized byte[] handle(byte[] raw)throws IOException{
            Wire.Msg m=Wire.parse(raw);
            if(m.has(1)){
                Wire.Msg cfg=m.msg(1);features=(int)cfg.number(1)&SUPPORTED;
                if((features&KEY)==0)throw new IOException("TV did not offer remote key control");
                Wire.Msg device=cfg.msg(2);
                String model=device.string(1).replaceAll("[\\p{Cntrl}]"," ").trim();
                if(!model.isEmpty())name=model.substring(0,Math.min(80,model.length()));
                byte[] info=Wire.b().number(3,1).string(4,"1").string(5,"com.aditya.sendapptotv").string(6,"3.2.0-preview").build();
                return Wire.one(1,Wire.b().number(1,features).data(2,info).build());
            }
            if(m.has(2)){active=true;return Wire.one(2,Wire.b().number(1,features).build());}
            if(m.has(8)){return Wire.one(9,Wire.b().number(1,m.msg(8).number(1)).build());}
            if(m.has(3))throw new IOException("TV rejected the remote message (code "+m.msg(3).number(1)+")");
            if(m.hasData(20)){
                Wire.Msg msg=m.msg(20),editor=msg.msg(1);
                if(!msg.hasData(2)){closeIme();}
                else{
                    int id=(int)editor.number(1),inputType=(int)editor.number(2);
                    String pkg=editor.string(12);
                    boolean newField=!focused||(hasField&&editor.hasNumber(1)&&id!=fieldId)||(!pkg.isEmpty()&&!pkg.equals(editorPackage));
                    if(!pkg.isEmpty())editorPackage=pkg;
                    if(editor.hasNumber(1)){fieldId=id;hasField=true;}
                    if(newField)privateEditor=false;
                    // Platform inputType values (where provided): don't mirror passwords.
                    int variation=inputType&0xfff;
                    privateEditor|=variation==0x81||variation==0x91||variation==0xe1||variation==0x12;
                    updateIme(msg.msg(2),newField,newField);
                }
            }
            if(m.hasData(21)){
                Wire.Msg msg=m.msg(21);
                // A batch edit/acknowledgement is not evidence of a focused
                // editor. It must not unlock the keyboard from the waiting state.
                if(focused){
                    if(!hasField&&msg.hasNumber(1))fieldId=(int)msg.number(1);
                    if(!hasCounter&&msg.hasNumber(2))textCounter=(int)msg.number(2);
                }
            }
            if(m.hasData(22)){
                Wire.Msg msg=m.msg(22);
                if(msg.hasData(2))updateIme(msg.msg(2),false,!focused);
            }
            if(m.hasData(23)&&ime.usable){
                Wire.Msg msg=m.msg(23);long a=msg.number(2),b=msg.number(3);
                if(a>=0&&b>=0&&a<=ime.value.length()&&b<=ime.value.length()&&ImeField.valid(ime.value,(int)a,(int)b))
                    ime=new ImeField(imeEpoch,++imeRevision,imeShow,fieldId,textCounter,true,true,ime.value,(int)a,(int)b);
            }
            if(m.has(24)){
                // External input invalidates the current document. Wait for a fresh
                // status; keep focus and do not replay any unconfirmed edits.
                imeEpoch++;ime=new ImeField(imeEpoch,++imeRevision,imeShow,fieldId,textCounter,focused,false,"",0,0);
            }
            if(m.has(40))active=true;
            return null;
        }
        synchronized byte[] liveEdit(LiveEditor.Edit edit){
            ImeField field=ime;
            if(!KeyboardPolicy.canSend(true,(features&IME)!=0,field,edit.epoch)||!field.usable||!field.value.equals(edit.base))return null;
            return replace(field.editor,field.counter,edit.start,edit.end,edit.insert);
        }
        synchronized byte[] type(String text,long expectedEpoch)throws IOException{
            if(!KeyboardPolicy.canSend(true,(features&IME)!=0,ime,expectedEpoch))return null;
            if(text.isEmpty()||text.length()>4000)throw new IOException("Enter 1–4000 characters");
            return TvProtocol.text(fieldId,textCounter,text);
        }
    }
}
