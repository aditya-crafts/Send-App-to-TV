package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.*;

public class AdbKeyboardCommandsTest {
    @Test public void asciiTextAndSpacesUseInputCommand(){
        assertEquals("input text 'next%stoppers' && echo __SATV_KEYBOARD_OK__",AdbKeyboardCommands.text("next toppers"));
    }
    @Test public void apostrophesAndShellMetacharactersRemainLiteral(){
        String value="a';$(id);&|";
        assertEquals("input text 'a'\\'';$(id);&|' && echo __SATV_KEYBOARD_OK__",AdbKeyboardCommands.text(value));
    }
    @Test public void literalPercentSIsNotConvertedToSpace(){
        assertEquals("input text 'x%' && input text 'sy' && echo __SATV_KEYBOARD_OK__",AdbKeyboardCommands.text("x%sy"));
    }
    @Test public void unsupportedTextRejectedBeforeSending(){
        for(String text:new String[]{"","a\nb","हिन्दी","😀"})assertThrows(IllegalArgumentException.class,()->AdbKeyboardCommands.text(text));
        assertThrows(IllegalArgumentException.class,()->AdbKeyboardCommands.text(new String(new char[501]).replace('\0','x')));
    }
    @Test public void onlyDirectionalAndKeyboardKeysAllowed(){
        for(int key:new int[]{4,19,20,21,22,23,62,66,67})assertEquals("input keyevent "+key+" && echo __SATV_KEYBOARD_OK__",AdbKeyboardCommands.key(key));
        assertThrows(IllegalArgumentException.class,()->AdbKeyboardCommands.key(26));
    }
    @Test public void missingConfirmationIsNotSuccess(){
        assertFalse(AdbKeyboardCommands.confirmed("Error: unsupported"));
        assertFalse(AdbKeyboardCommands.confirmed("prefix__SATV_KEYBOARD_OK__"));
        assertTrue(AdbKeyboardCommands.confirmed("output\r\n__SATV_KEYBOARD_OK__\r\n"));
    }
}
