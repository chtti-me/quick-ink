package tw.local.quickink;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.graphics.*;
import java.io.*;
import java.util.*;

final class Library extends SQLiteOpenHelper {
    final File folder;
    Library(Context context){super(context,"pages.sqlite",null,1);folder=context.getFilesDir();}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE page(id TEXT PRIMARY KEY,w INTEGER,h INTEGER,photo INTEGER,pos INTEGER,modified INTEGER)");
        db.execSQL("CREATE TABLE stroke(page TEXT,seq INTEGER,data BLOB,PRIMARY KEY(page,seq))");
    }
    @Override public void onUpgrade(SQLiteDatabase d,int old,int next){throw new IllegalStateException();}
    static final class Page {
        final String id; final int w,h; final boolean photo;
        int pos; final ArrayList<Ink> strokes=new ArrayList<>();
        Page(String id,int w,int h,boolean photo){this.id=id;this.w=w;this.h=h;this.photo=photo;}
    }
    Page fresh(int w,int h,boolean photo){return new Page(UUID.randomUUID().toString(),w,h,photo);}
    File image(String id){return new File(folder,id+".png");}
    File thumb(String id){return new File(folder,id+".jpg");}
    void register(Page p){
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO page VALUES(?,?,?,?,?,?)",
                new Object[]{p.id,p.w,p.h,p.photo?1:0,p.pos,System.currentTimeMillis()});
    }
    void add(Page p,Ink ink){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try {
            register(p);
            db.execSQL("DELETE FROM stroke WHERE page=? AND seq>=?",new Object[]{p.id,p.pos});
            db.execSQL("INSERT INTO stroke VALUES(?,?,?)",new Object[]{p.id,p.pos,ink.encode()});
            position(p,p.pos+1);db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        while(p.strokes.size()>p.pos)p.strokes.remove(p.strokes.size()-1);
        p.strokes.add(ink);p.pos++;
    }
    void position(Page p,int next){
        getWritableDatabase().execSQL("UPDATE page SET pos=?, modified=? WHERE id=?",new Object[]{next,System.currentTimeMillis(),p.id});
    }
    Page load(String id){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT w,h,photo,pos FROM page WHERE id=?",new String[]{id})){
            if(!c.moveToFirst())return null;
            Page p=new Page(id,c.getInt(0),c.getInt(1),c.getInt(2)!=0);p.pos=c.getInt(3);
            try(Cursor rows=getReadableDatabase().rawQuery("SELECT data FROM stroke WHERE page=? ORDER BY seq",new String[]{id})){
                while(rows.moveToNext())p.strokes.add(Ink.decode(rows.getBlob(0)));
            }
            return p;
        }
    }
    Cursor list(){return getReadableDatabase().rawQuery("SELECT id, modified, photo FROM page ORDER BY modified DESC",null);}
}
