package com.aditya.sendapptotv;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

/** Async, size-bounded previews. No file execution or network requests. */
final class BrowserThumbnails implements AutoCloseable {
    private static final int PIXELS=112;
    private final Context context;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor pool=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(32));
    private final LruCache<String,Result> cache=new LruCache<>(112);
    private final Map<String,List<WeakReference<ImageView>>> pending=new HashMap<>();
    private boolean closed;
    private static final class Result {
        final Bitmap bitmap;
        Result(Bitmap bitmap) { this.bitmap=bitmap; }
    }
    BrowserThumbnails(Context context) { this.context=context; }

    void bind(ImageView icon,String name,boolean folder,Uri uri,String appId,long date,long size) {
        String ext=ThumbnailRules.extension(name);
        String key= appId!=null ? "app:"+appId+":"+date : uri==null ? null : uri.toString()+":"+date+":"+size;
        icon.setTag(key);
        icon.setImageTintList(ColorStateList.valueOf(ThemePrefs.color(context,R.color.accent)));
        icon.setImageResource(folder?R.drawable.ic_browse_folder:appId!=null||FileBrowserRules.isPackage(name)?
                R.drawable.ic_package: image(ext)?R.drawable.ic_thumbnail_image:video(ext)?R.drawable.ic_thumbnail_video:
                Arrays.asList("mp3","m4a","aac","wav","flac","ogg","opus").contains(ext)?R.drawable.ic_thumbnail_audio:
                Arrays.asList("zip","rar","7z","tar","gz").contains(ext)?R.drawable.ic_thumbnail_archive:
                R.drawable.ic_file);
        if (folder||key==null||closed||!(appId!=null||FileBrowserRules.isPackage(name)||image(ext)||video(ext)||"pdf".equals(ext))) return;
        Result existing=cache.get(key);
        if (existing!=null) { show(icon,existing.bitmap); return; }
        List<WeakReference<ImageView>> waiting=pending.get(key);
        if(waiting!=null) {
            for(WeakReference<ImageView> ref:waiting) if(ref.get()==icon) return;
            if(waiting.size()<24) waiting.add(new WeakReference<>(icon));
            return;
        }
        waiting=new ArrayList<>(); waiting.add(new WeakReference<>(icon)); pending.put(key,waiting);
        try {
            pool.execute(() -> {
                Bitmap bitmap=null;
                try {
                    if (!Thread.currentThread().isInterrupted()) bitmap=extract(uri,appId,ext,size);
                } catch(IOException|RuntimeException ignored) {}
                final Bitmap preview=bitmap;
                ui.post(() -> {
                    List<WeakReference<ImageView>> targets=pending.remove(key);
                    if(closed) return;
                    cache.put(key,new Result(preview));
                    if(targets!=null) for(WeakReference<ImageView> ref:targets) {
                        ImageView view=ref.get();
                        if(view!=null&&key.equals(view.getTag())) show(view,preview);
                    }
                });
            });
        } catch(RejectedExecutionException ignored) { pending.remove(key); }
    }
    private static void show(ImageView view,Bitmap bitmap) {
        if(bitmap==null) return;
        view.setImageTintList(null);
        view.setImageBitmap(bitmap);
    }
    private static boolean image(String ext) { return Arrays.asList("jpg","jpeg","png","webp","gif","bmp","heic","heif","avif").contains(ext); }
    private static boolean video(String ext) { return Arrays.asList("mp4","mkv","webm","mov","avi","m4v","3gp","ts").contains(ext); }
    private Bitmap extract(Uri uri,String appId,String ext,long size) throws IOException {
        if(appId!=null) {
            try { return draw(context.getPackageManager().getApplicationIcon(appId)); }
            catch(PackageManager.NameNotFoundException e) { return null; }
        }
        if(uri==null) return null;
        if(Arrays.asList("apk","xapk","apkm").contains(ext)) return apk(uri,ext,size);
        if(image(ext)) {
            BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inJustDecodeBounds=true;
            try(InputStream in=context.getContentResolver().openInputStream(uri)) {
                if(in==null) return null;
                BitmapFactory.decodeStream(in,null,opts);
            }
            int largest=Math.max(opts.outWidth,opts.outHeight);
            if(largest<=0) return null;
            opts.inSampleSize=1;
            while(largest/opts.inSampleSize>PIXELS*2 && opts.inSampleSize<65536) opts.inSampleSize*=2;
            opts.inJustDecodeBounds=false;
            try(InputStream in=context.getContentResolver().openInputStream(uri)) {
                return in==null?null:fit(BitmapFactory.decodeStream(in,null,opts));
            }
        }
        if(video(ext) && Build.VERSION.SDK_INT>=27) {
            MediaMetadataRetriever retriever=new MediaMetadataRetriever();
            try {
                retriever.setDataSource(context,uri);
                return fit(retriever.getScaledFrameAtTime(-1,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,PIXELS,PIXELS));
            } finally { retriever.release(); }
        }
        if("pdf".equals(ext)) {
            ParcelFileDescriptor descriptor=context.getContentResolver().openFileDescriptor(uri,"r");
            if(descriptor==null) return null;
            PdfRenderer renderer;
            try { renderer=new PdfRenderer(descriptor); }
            catch(IOException|RuntimeException e) { descriptor.close(); throw e; }
            try(PdfRenderer opened=renderer) {
                if(opened.getPageCount()==0) return null;
                try(PdfRenderer.Page page=opened.openPage(0)) {
                    float ratio=(float)PIXELS/Math.max(page.getWidth(),page.getHeight());
                    Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(page.getWidth()*ratio)),
                            Math.max(1,Math.round(page.getHeight()*ratio)),Bitmap.Config.ARGB_8888);
                    b.eraseColor(Color.WHITE);
                    page.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return b;
                }
            }
        }
        return null;
    }
    private File local(Uri uri) throws IOException {
        if(!(context.getPackageName()+".localfiles").equals(uri.getAuthority())||uri.getPathSegments().size()!=2||
                !SharedStorage.hasAccess(context)) return null;
        File file=new File(uri.getPathSegments().get(1)).getCanonicalFile();
        return SharedStorage.volumeFor(context,file)!=null && file.isFile() && file.canRead()?file:null;
    }
    private Bitmap apk(Uri uri,String ext,long size) throws IOException {
        File file=local(uri), copied=null, base=null;
        try {
            if(file==null) {
                if(!ThumbnailRules.copyable(size)) return null;
                copied=File.createTempFile("thumb-", "."+ext,context.getCacheDir());
                try(InputStream in=context.getContentResolver().openInputStream(uri)) {
                    if(in==null) return null; copy(in,copied);
                }
                file=copied;
            }
            if(!"apk".equals(ext)) {
                try(ZipFile zip=new ZipFile(file)) {
                    ZipEntry best=null; int rank=0, count=0;
                    Enumeration<? extends ZipEntry> entries=zip.entries();
                    while(entries.hasMoreElements()) {
                        if(++count>4096||Thread.currentThread().isInterrupted()) return null;
                        ZipEntry candidate=entries.nextElement();
                        int score=candidate.isDirectory()?0:ThumbnailRules.rankApk(candidate.getName());
                        if(score>rank&&ThumbnailRules.copyable(candidate.getSize())) { rank=score; best=candidate; }
                    }
                    if(best==null) return null;
                    base=File.createTempFile("thumb-base-", ".apk",context.getCacheDir());
                    try(InputStream in=zip.getInputStream(best)) { copy(in,base); }
                }
                file=base;
            }
            PackageManager pm=context.getPackageManager();
            PackageInfo info=pm.getPackageArchiveInfo(file.getPath(),0);
            if(info==null||info.applicationInfo==null) return null;
            ApplicationInfo app=info.applicationInfo;
            app.sourceDir=file.getPath(); app.publicSourceDir=file.getPath();
            return draw(app.loadIcon(pm));
        } finally {
            if(base!=null) base.delete();
            if(copied!=null) copied.delete();
        }
    }
    private static void copy(InputStream in,File destination) throws IOException {
        try(OutputStream out=new FileOutputStream(destination)) {
            byte[] buffer=new byte[65536]; long count=0; int len;
            while((len=in.read(buffer))!=-1) {
                if(Thread.currentThread().isInterrupted()||(count+=len)>ThumbnailRules.MAX_COPY)
                    throw new IOException("Preview size limit");
                out.write(buffer,0,len);
            }
        }
    }
    private static Bitmap fit(Bitmap b) {
        if(b==null) return null;
        int max=Math.max(b.getWidth(),b.getHeight());
        if(max<=PIXELS) return b;
        float scale=(float)PIXELS/max;
        return Bitmap.createScaledBitmap(b,Math.max(1,Math.round(b.getWidth()*scale)),
                Math.max(1,Math.round(b.getHeight()*scale)),true);
    }
    private static Bitmap draw(Drawable d) {
        if(d==null) return null;
        Bitmap bitmap=Bitmap.createBitmap(PIXELS,PIXELS,Bitmap.Config.ARGB_8888);
        d.setBounds(0,0,PIXELS,PIXELS); d.draw(new Canvas(bitmap)); return bitmap;
    }
    @Override public void close() {
        closed=true; pool.shutdownNow(); pending.clear(); cache.evictAll();
    }
}
