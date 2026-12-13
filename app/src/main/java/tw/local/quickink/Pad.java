package tw.local.quickink;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public class Pad extends Activity {
    private static final int GREEN=0xff123f39, PAPER=0xfff4f3ec, DARK=0xff253b36;
    private static final int[] COLORS={0xff202b2a,0xffbd3c34,0xff2467a1,0xff198066,0xffebbf33,0xff8258a2,0xfff18444,0xffffffff};
    private static final int PICK=21, WRITE_PERMISSION=22;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private Library library;
    private Paper paper;
    private SharedPreferences prefs;
    private TextView undo,redo,brush,arrow,oval,eraser,heading;
    private final TextView[] favorites=new TextView[3];
    private int selected;
    private boolean crop;
    private long generation;
    private Uri pendingImport;
    private ProgressBar progress;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        library=new Library(this);prefs=getSharedPreferences("tools",MODE_PRIVATE);
        build();
        selected=prefs.getInt("selected",0);pickFavorite(selected);
        boolean nativePen=getPackageManager().hasSystemFeature("com.sec.feature.spen_usp");
        paper.penOnly=prefs.getBoolean("penOnly",nativePen);
        crop=prefs.getBoolean("crop",true);
        Library.Page restored=saved==null?null:library.load(saved.getString("page",""));
        if(restored!=null)openDraft(restored);else blank();
        Uri pending=saved==null?null:saved.getParcelable("pending");
        if(pending!=null)importPhoto(pending);
        else if(saved==null)incoming(getIntent());
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);generation++;pendingImport=null;progress.setVisibility(View.GONE);
        if(!incoming(intent))blank();
    }
    private boolean incoming(Intent intent){
        if(!Intent.ACTION_SEND.equals(intent.getAction()))return false;
        Object stream=intent.getParcelableExtra(Intent.EXTRA_STREAM);
        Uri uri=stream instanceof Uri?(Uri)stream:null;
        if(uri==null && intent.getClipData()!=null && intent.getClipData().getItemCount()>0)uri=intent.getClipData().getItemAt(0).getUri();
        importPhoto(uri);return true;
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putString("page",paper.page.id);out.putParcelable("pending",pendingImport);
    }
    @Override protected void onPause(){super.onPause();paper.thumbnail();}
    @Override protected void onDestroy(){io.shutdown();library.close();super.onDestroy();}
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setGravity(Gravity.CENTER_VERTICAL);v.setBaselineAligned(false);return v;}
    private void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    private TextView label(String text,int sp,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(sp);v.setTextColor(color);v.setGravity(Gravity.CENTER);v.setSingleLine();
        return v;
    }
    private void surface(View v,int color,int radius,int edge){
        GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(radius));
        if(edge!=0)bg.setStroke(dp(1),edge);v.setBackground(bg);
    }
    private TextView action(LinearLayout parent,String title,String desc,Runnable run,int width){
        TextView b=label(title,15,DARK);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setFocusable(true);
        b.setContentDescription(desc);b.setOnClickListener(v->run.run());
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width==0?0:dp(width),dp(46),width==0?1:0);
        parent.addView(b,p);return b;
    }
    private void build(){
        LinearLayout root=column();root.setBackgroundColor(PAPER);setContentView(root);
        LinearLayout top=row();pad(top,5,3);top.setBackgroundColor(GREEN);
        heading=label("隨手箋",21,0xfffff7e8);heading.setTypeface(Typeface.SERIF,Typeface.BOLD);top.addView(heading,new LinearLayout.LayoutParams(0,dp(46),1));
        undo=action(top,"↶","復原",()->paper.history(-1),40);
        redo=action(top,"↷","重做",()->paper.history(1),40);
        for(TextView v:new TextView[]{undo,redo}){v.setTextSize(24);v.setTextColor(-1);}
        TextView share=action(top,"分享","分享 PNG 圖片",()->export(true),66);surface(share,0xffffe5bf,14,0);
        root.addView(top);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.GONE);root.addView(progress,-1,dp(3));
        paper=new Paper(this,library);paper.changed=this::refresh;
        root.addView(paper,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout pens=row();pad(pens,4,3);root.addView(pens);
        for(int i=0;i<3;i++){int n=i;favorites[i]=action(pens,"","",()->pickFavorite(n),0);
            favorites[i].setOnLongClickListener(v->{edit(n);return true;});}
        LinearLayout tools=row();root.addView(tools);
        brush=action(tools,"筆刷","設定筆刷、顏色及粗細",()->edit(selected),0);
        arrow=action(tools,"↗ 箭頭","畫箭頭",()->shape(Ink.ARROW),0);
        oval=action(tools,"◯ 圈選","畫橢圓",()->shape(Ink.OVAL),0);
        eraser=action(tools,"擦除","橡皮擦",()->shape(Ink.ERASE),0);
        action(tools,"更多","圖片、草稿與設定",this::menu,0);
    }
    private int favTool(int n){return prefs.getInt("tool"+n,n==2?Ink.HIGHLIGHT:Ink.BALL);}
    private int favColor(int n){return prefs.getInt("color"+n,COLORS[n==2?4:n]);}
    private float favWidth(int n){return prefs.getFloat("width"+n,n==2?11:n==1?9:5);}
    private void pickFavorite(int n){
        selected=n;prefs.edit().putInt("selected",n).apply();
        paper.tool=favTool(n);paper.color=favColor(n);paper.width=favWidth(n);refresh();
    }
    private void shape(int type){if(paper.tool==type){pickFavorite(selected);return;}paper.tool=type;refresh();}
    private void refresh(){
        if(paper.page!=null){
            undo.setEnabled(paper.page.pos>0);redo.setEnabled(paper.page.pos<paper.page.strokes.size());
            undo.setAlpha(undo.isEnabled()?1:.35f);redo.setAlpha(redo.isEnabled()?1:.35f);
            heading.setText(paper.page.photo?"照片標註":"隨手箋");
        }
        for(int i=0;i<3;i++){
            TextView v=favorites[i];boolean chosen=selected==i;
            surface(v,chosen?0xffdbe9df:PAPER,12,chosen?0xffa8bdb0:0);
            String title=Ink.NAMES[favTool(i)];
            android.text.SpannableString name=new android.text.SpannableString("● "+title);
            name.setSpan(new android.text.style.ForegroundColorSpan(favColor(i)),0,1,0);v.setText(name);
            v.setContentDescription("愛用筆 "+(i+1)+" "+title+"，長按編輯");
        }
        int[] types={Ink.ARROW,Ink.OVAL,Ink.ERASE};TextView[] buttons={arrow,oval,eraser};
        for(int i=0;i<types.length;i++)surface(buttons[i],paper.tool==types[i]?0xffdddfcf:PAPER,10,0);
    }
    private void blank(){
        paper.thumbnail();
        paper.open(library.fresh(1080,1540,false),null);
    }
    private void openDraft(Library.Page p){
        Bitmap bg=p.photo?BitmapFactory.decodeFile(library.image(p.id).getPath()):null;
        if(p.photo && bg==null){if(paper.page==null)blank();message("無法讀取草稿照片");return;}
        paper.thumbnail();paper.open(p,bg);
    }
    private void menu(){
        String[] items={"匯入照片或截圖","草稿簿","另存 PNG 至相簿","開新紙",
                paper.penOnly?"輸入方式 · 只用筆":"輸入方式 · 手指與筆",crop?"白紙分享 · 自動裁邊":"白紙分享 · 整張"};
        new AlertDialog.Builder(this).setTitle("畫板").setItems(items,(d,i)->{
            switch(i){
                case 0 -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),PICK);
                case 1 -> drafts();
                case 2 -> export(false);
                case 3 -> {generation++;pendingImport=null;progress.setVisibility(View.GONE);blank();}
                case 4 -> {paper.penOnly=!paper.penOnly;prefs.edit().putBoolean("penOnly",paper.penOnly).apply();message(paper.penOnly?"只用筆書寫":"可用手指與筆書寫");}
                case 5 -> {crop=!crop;prefs.edit().putBoolean("crop",crop).apply();message(crop?"白紙分享會裁掉空白":"分享整張白紙");}
            }
        }).show();
    }
    private void drafts(){
        paper.thumbnail();
        ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();
        SimpleDateFormat date=new SimpleDateFormat("MM/dd HH:mm",Locale.TAIWAN);
        try(Cursor c=library.list()){while(c.moveToNext()){ids.add(c.getString(0));labels.add((c.getInt(2)==1?"照片標註":"手寫筆記")+"　"+date.format(new Date(c.getLong(1))));}}
        if(ids.isEmpty()){message("寫下第一筆，就會自動存入草稿簿");return;}
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return ids.size();}public Object getItem(int i){return ids.get(i);}public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                LinearLayout line=row();pad(line,12,4);ImageView img=new ImageView(Pad.this);
                img.setImageBitmap(BitmapFactory.decodeFile(library.thumb(ids.get(i)).getPath()));img.setBackgroundColor(-1);
                line.addView(img,dp(54),dp(54));TextView text=label(labels.get(i),16,DARK);pad(text,9,0);line.addView(text);return line;
            }
        };
        new AlertDialog.Builder(this).setTitle("草稿簿").setAdapter(adapter,(d,i)->{
            generation++;pendingImport=null;progress.setVisibility(View.GONE);openDraft(library.load(ids.get(i)));}).setNegativeButton("關閉",null).show();
    }
    private void edit(int slot){
        LinearLayout box=column();pad(box,16,8);
        Spinner types=new Spinner(this);ArrayAdapter<String> names=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,Arrays.copyOf(Ink.NAMES,5));
        types.setAdapter(names);types.setSelection(favTool(slot));box.addView(types);
        EditText hex=new EditText(this);hex.setSingleLine();hex.setHint("色碼 RRGGBB");hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        hex.setText(String.format(Locale.ROOT,"#%06X",favColor(slot)&0xffffff));
        LinearLayout colors=row();box.addView(colors);
        for(int color:COLORS){TextView sw=label("●",25,color);sw.setContentDescription(String.format(Locale.ROOT,"色碼 %06X",color&0xffffff));sw.setFocusable(true);
            sw.setOnClickListener(v->hex.setText(String.format(Locale.ROOT,"#%06X",color&0xffffff)));colors.addView(sw,new LinearLayout.LayoutParams(0,dp(42),1));}
        box.addView(hex);
        TextView sizeLabel=label("",14,DARK);box.addView(sizeLabel);
        SeekBar size=new SeekBar(this);size.setContentDescription("筆畫粗細");size.setMax(39);size.setProgress(Math.round(favWidth(slot))-1);box.addView(size);
        View preview=new View(this){
            protected void onDraw(Canvas c){
                c.drawColor(-1);float scale=getWidth()/500f;if(scale<=0)return;
                c.save();c.translate(0,getHeight()/2f);c.scale(scale,scale);
                Ink ink=new Ink(types.getSelectedItemPosition(),parsed(hex,favColor(slot)),size.getProgress()+1);
                for(int i=20;i<480;i+=3)ink.add(i,(float)Math.sin(i*.021)*18,i/500f);
                ink.draw(c);c.restore();
            }
        };
        box.addView(preview,-1,dp(56));
        types.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> a){} public void onItemSelected(AdapterView<?> a,View v,int i,long id){preview.invalidate();}});
        hex.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){preview.invalidate();}public void afterTextChanged(android.text.Editable s){}});
        sizeLabel.setText("粗細　"+(size.getProgress()+1));
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int p,boolean u){sizeLabel.setText("粗細　"+(p+1));preview.invalidate();}});
        ScrollView scroll=new ScrollView(this);scroll.addView(box);box.setFocusableInTouchMode(true);box.requestFocus();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("愛用筆 "+(slot+1)).setView(scroll).setNegativeButton("取消",null).setPositiveButton("套用",null).create();
        dialog.show();dialog.getButton(-1).setOnClickListener(v->{
            if(!hex.getText().toString().matches("#?[0-9a-fA-F]{6}")){hex.setError("請輸入六位十六進位色碼");return;}
            prefs.edit().putInt("tool"+slot,types.getSelectedItemPosition()).putInt("color"+slot,parsed(hex,0)).putFloat("width"+slot,size.getProgress()+1).apply();
            pickFavorite(slot);dialog.dismiss();
        });
    }
    private int parsed(EditText hex,int fallback){
        String s=hex.getText().toString().replace("#","");
        try{return s.length()==6?0xff000000|Integer.parseInt(s,16):fallback;}catch(NumberFormatException e){return fallback;}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK && result==RESULT_OK && data!=null)importPhoto(data.getData());
    }
    private void importPhoto(Uri uri){
        if(uri==null || !"content".equals(uri.getScheme())){message("無法開啟這張圖片");return;}
        long token=++generation;pendingImport=uri;progress.setVisibility(View.VISIBLE);
        io.execute(()->{
            File file=null;
            try {
                Bitmap photo=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,src)->{
                    int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                    double scale=Math.min(1,Math.min(3072d/Math.max(w,h),Math.sqrt(3000000d/((double)w*h))));
                    decoder.setTargetSize(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)));decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                Library.Page next=library.fresh(photo.getWidth(),photo.getHeight(),true);
                file=library.image(next.id);writePng(photo,new FileOutputStream(file));
                File stored=file;
                runOnUiThread(()->{
                    if(isDestroyed()||token!=generation){stored.delete();return;}
                    pendingImport=null;progress.setVisibility(View.GONE);paper.thumbnail();library.register(next);paper.open(next,photo);
                });
            }catch(Exception|OutOfMemoryError e){
                if(file!=null)file.delete();
                runOnUiThread(()->{if(!isDestroyed()&&token==generation){pendingImport=null;progress.setVisibility(View.GONE);message("無法讀取圖片，請重新從相簿選取");}});
            }
        });
    }
    private static void writePng(Bitmap b,OutputStream stream)throws IOException{
        if(stream==null)throw new IOException();
        try(OutputStream out=stream){if(!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();}
    }
    private void export(boolean share){
        if(progress.getVisibility()==View.VISIBLE){message("圖片處理中");return;}
        if(!paper.page.photo && paper.page.pos==0){message("先在紙上寫點東西");return;}
        if(!share && Build.VERSION.SDK_INT==28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},WRITE_PERMISSION);return;
        }
        Bitmap snapshot=paper.export(share && crop);progress.setVisibility(View.VISIBLE);
        io.execute(()->{
            try{
                if(share){
                    File dir=new File(getCacheDir(),"shares");dir.mkdirs();
                    File[] files=dir.listFiles();if(files!=null)for(File f:files)if(f.lastModified()<System.currentTimeMillis()-7L*86400000)f.delete();
                    String name=UUID.randomUUID()+".png";writePng(snapshot,new FileOutputStream(new File(dir,name)));
                    Uri uri=Uri.parse("content://tw.local.quickink.images/"+name);
                    Intent send=new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    send.setClipData(ClipData.newUri(getContentResolver(),"隨手箋",uri));
                    runOnUiThread(()->{if(!isDestroyed()&&!isFinishing())startActivity(Intent.createChooser(send,"分享圖片"));});
                }else{
                    ContentValues meta=new ContentValues();meta.put(MediaStore.Images.Media.DISPLAY_NAME,"隨手箋-"+System.currentTimeMillis()+".png");meta.put(MediaStore.Images.Media.MIME_TYPE,"image/png");
                    if(Build.VERSION.SDK_INT>=29){meta.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/隨手箋");meta.put(MediaStore.Images.Media.IS_PENDING,1);}
                    Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,meta);
                    if(uri==null)throw new IOException();
                    try{
                        writePng(snapshot,getContentResolver().openOutputStream(uri));
                        if(Build.VERSION.SDK_INT>=29){meta.clear();meta.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,meta,null,null);}
                    }catch(Exception e){getContentResolver().delete(uri,null,null);throw e;}
                    runOnUiThread(()->message("圖片已存入相簿"));
                }
            }catch(Exception e){runOnUiThread(()->message("匯出失敗，請確認儲存空間"));}
            finally{snapshot.recycle();runOnUiThread(()->{if(!isDestroyed()&&pendingImport==null)progress.setVisibility(View.GONE);});}
        });
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==WRITE_PERMISSION && grants.length>0){if(grants[0]==PackageManager.PERMISSION_GRANTED)export(false);else message("需要儲存權限才能寫入相簿，仍可使用分享");}
    }
    private void message(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
}
