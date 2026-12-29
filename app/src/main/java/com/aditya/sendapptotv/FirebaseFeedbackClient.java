package com.aditya.sendapptotv;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;

/** Lightweight Firebase Auth and Firestore HTTPS client. No admin credentials or read access. */
final class FirebaseFeedbackClient {
    private final Context context;
    private final SharedPreferences prefs;
    private final String key,project;
    FirebaseFeedbackClient(Context context){
        this.context=context.getApplicationContext();
        prefs=this.context.getSharedPreferences("feedback_auth",Context.MODE_PRIVATE);
        key=context.getString(R.string.feedback_api_key);
        project=context.getString(R.string.feedback_project);
    }
    private static final class Auth {
        final String token,uid;
        Auth(String token,String uid){this.token=token;this.uid=uid;}
    }
    static final class Failure extends IOException {
        final int code;
        final String status;
        Failure(int code,String status,String message){super(message);this.code=code;this.status=status;}
    }
    private String fingerprint(){
        try {
            PackageManager pm=context.getPackageManager();
            PackageInfo info=pm.getPackageInfo(context.getPackageName(),Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
            Signature[] signatures=Build.VERSION.SDK_INT>=28?info.signingInfo.getApkContentsSigners():info.signatures;
            byte[] digest=MessageDigest.getInstance("SHA-1").digest(signatures[0].toByteArray());
            StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format(Locale.ROOT,"%02X",b&255));
            return out.toString();
        }catch(Exception e){return "";}
    }
    private JSONObject post(String endpoint,String token,String type,String body,boolean authCall)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(endpoint).openConnection();
        try {
            c.setRequestMethod("POST");c.setConnectTimeout(15000);c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(false);c.setDoOutput(true);
            c.setRequestProperty("Content-Type",type);c.setRequestProperty("Accept","application/json");
            if(token!=null)c.setRequestProperty("Authorization","Bearer "+token);
            if(authCall){c.setRequestProperty("X-Android-Package",context.getPackageName());String f=fingerprint();if(!f.isEmpty())c.setRequestProperty("X-Android-Cert",f);}
            byte[] bytes=body.getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            int code=c.getResponseCode();
            InputStream stream=code>=200&&code<300?c.getInputStream():c.getErrorStream();
            ByteArrayOutputStream response=new ByteArrayOutputStream();
            if(stream!=null)try(InputStream in=stream){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(response.size()+n>262144)throw new IOException("Unexpected server response.");response.write(b,0,n);}}
            JSONObject json;try{json=new JSONObject(new String(response.toByteArray(),StandardCharsets.UTF_8));}
            catch(Exception e){throw new Failure(code,"","Unexpected feedback server response.");}
            if(code<200||code>=300){
                JSONObject error=json.optJSONObject("error");
                String status=error==null?"":error.optString("status");
                String message=error==null?"":error.optString("message");
                // Do not expose raw server responses, tokens or request metadata.
                if(authCall&&(message.contains("OPERATION_NOT_ALLOWED")||message.contains("ADMIN_ONLY_OPERATION")))throw new Failure(code,"","Feedback is not enabled yet. Please try later.");
                if(authCall&&(message.contains("INVALID_REFRESH_TOKEN")||message.contains("TOKEN_EXPIRED")||message.contains("USER_NOT_FOUND")||message.contains("USER_DISABLED")||message.contains("INVALID_GRANT")))status="INVALID_SESSION";
                throw new Failure(code,status,code==429?"Too many requests. Try again later.":code==403?"Feedback was rejected. Wait at least 10 seconds and try again; if the problem persists, contact the developer.":"Feedback service unavailable. Please try again later.");
            }
            return json;
        }finally{c.disconnect();}
    }
    private Auth auth()throws Exception{
        String refresh=prefs.getString("refresh","");
        String enc=URLEncoder.encode(key,"UTF-8");
        if(!refresh.isEmpty()){
            try{
                JSONObject answer=post("https://securetoken.googleapis.com/v1/token?key="+enc,null,"application/x-www-form-urlencoded","grant_type=refresh_token&refresh_token="+URLEncoder.encode(refresh,"UTF-8"),true);
                Auth a=new Auth(answer.getString("id_token"),answer.getString("user_id"));
                prefs.edit().putString("refresh",answer.getString("refresh_token")).apply();return a;
            }catch(Failure e){if(!"INVALID_SESSION".equals(e.status))throw e;prefs.edit().remove("refresh").apply();}
        }
        JSONObject answer=post("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key="+enc,null,"application/json",new JSONObject().put("returnSecureToken",true).toString(),true);
        Auth a=new Auth(answer.getString("idToken"),answer.getString("localId"));
        prefs.edit().putString("refresh",answer.getString("refreshToken")).apply();return a;
    }
    private static JSONObject str(String s)throws Exception{return new JSONObject().put("stringValue",s);}
    private static JSONObject doc(String name,JSONObject fields)throws Exception{return new JSONObject().put("name",name).put("fields",fields);}
    private static JSONArray timestamp(String field)throws Exception{return new JSONArray().put(new JSONObject().put("fieldPath",field).put("setToServerValue","REQUEST_TIME"));}
    synchronized void submit(FeedbackForm form)throws Exception{
        Auth a=auth();
        String base="projects/"+project+"/databases/(default)/documents";
        String id=UUID.randomUUID().toString();
        JSONObject fields=new JSONObject().put("uid",str(a.uid)).put("description",str(form.description))
                .put("appVersion",str(form.version)).put("androidVersion",str(form.androidVersion));
        if(form.includeLogs)fields.put("logs",str(form.logs));
        JSONObject report=new JSONObject().put("update",doc(base+"/"+form.collection()+"/"+id,fields))
                .put("updateTransforms",timestamp("createdAt")).put("currentDocument",new JSONObject().put("exists",false));
        JSONObject limitFields=new JSONObject().put("reportId",str(id)).put("collection",str(form.collection()));
        JSONObject throttle=new JSONObject().put("update",doc(base+"/feedback_limits/"+a.uid,limitFields))
                .put("updateTransforms",timestamp("lastSubmission"));
        JSONObject request=new JSONObject().put("writes",new JSONArray().put(report).put(throttle));
        JSONObject result=post("https://firestore.googleapis.com/v1/projects/"+project+"/databases/(default)/documents:commit",a.token,"application/json",request.toString(),false);
        if(!result.has("commitTime"))throw new IOException("Submission could not be confirmed.");
    }
}
