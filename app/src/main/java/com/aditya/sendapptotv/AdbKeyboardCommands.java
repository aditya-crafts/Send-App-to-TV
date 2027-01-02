package com.aditya.sendapptotv;

/** Only explicit text and approved navigation keys can reach the ADB keyboard. */
final class AdbKeyboardCommands {
    static final int MAX_TEXT=500;
    static final String SUCCESS="__SATV_KEYBOARD_OK__";
    private AdbKeyboardCommands(){}
    static String text(String value){
        if(value==null||value.isEmpty())throw new IllegalArgumentException("Enter text to send.");
        if(value.length()>MAX_TEXT)throw new IllegalArgumentException("Send up to 500 characters at a time.");
        StringBuilder script=new StringBuilder(),part=new StringBuilder();
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c<32||c>126)throw new IllegalArgumentException("Manual typing supports basic English letters, numbers and symbols. Use Automatic mode for other languages.");
            // Android's input text replaces %s with a space. Split literal %s across calls.
            if(c=='s'&&i>0&&value.charAt(i-1)=='%')append(script,part);
            part.append(c==' '?"%s":String.valueOf(c));
        }
        append(script,part);
        return finish(script.toString());
    }
    private static void append(StringBuilder script,StringBuilder part){
        if(part.length()==0)return;
        if(script.length()>0)script.append(" && ");
        script.append("input text ").append("'").append(part.toString().replace("'","'\\''")).append("'");
        part.setLength(0);
    }
    static String key(int code){
        switch(code){case 4:case 19:case 20:case 21:case 22:case 23:case 62:case 66:case 67:break;
            default:throw new IllegalArgumentException("Unsupported keyboard control.");}
        return finish("input keyevent "+code);
    }
    private static String finish(String cmd){return cmd+" && echo "+SUCCESS;}
    static boolean confirmed(String output){if(output==null)return false;for(String line:output.split("\\r?\\n"))if(SUCCESS.equals(line.trim()))return true;return false;}
}
