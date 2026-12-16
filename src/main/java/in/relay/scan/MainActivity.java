package in.relay.scan;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.camera.core.*;
import androidx.camera.view.PreviewView;
import androidx.camera.lifecycle.ProcessCameraProvider;
import java.util.concurrent.*;

public class MainActivity extends ComponentActivity {
    static final int BG=0xff0b1216, CARD=0xff19252d, WHITE=0xfff5faff, DIM=0xffaec1cc, MINT=0xff7cffd0;
    LinearLayout page;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler ui=new Handler(Looper.getMainLooper());
    PreviewView preview;
    ProcessCameraProvider provider;
    TextView status;
    long nextFrame;
    boolean importing;

    CameraInfo info;
    void stopCamera(){
        if(preview!=null)preview.getPreviewStreamState().removeObservers(this);
        if(info!=null){
            info.getCameraState().removeObservers(this);
            info.getTorchState().removeObservers(this);
            info=null;
        }
        preview=null;
        if(provider!=null)provider.unbindAll();
    }
    void startCamera(PreviewView target){
        var future=ProcessCameraProvider.getInstance(this);
        future.addListener(()->{
            if(preview!=target || isDestroyed())return;
            try{
                provider=future.get();
                Preview feed=new Preview.Builder().build();
                feed.setSurfaceProvider(target.getSurfaceProvider());
                ImageAnalysis analysis=new ImageAnalysis.Builder()
                        .setTargetResolution(new android.util.Size(1280,960))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                analysis.setAnalyzer(worker,image->{
                    try{
                        long now=SystemClock.elapsedRealtime();
                        if(now<nextFrame)return;
                        nextFrame=now+130;
                        ImageProxy.PlaneProxy y=image.getPlanes()[0];
                        String qr=Qr.camera(y.getBuffer(),image.getWidth(),image.getHeight(),y.getRowStride(),y.getPixelStride());
                        if(qr!=null)ui.post(()->{
                            if(preview==target && active && !importing) accept(qr);
                        });
                    }catch(RuntimeException e){
                        ui.post(()->{if(preview==target)status.setText("Frame unreadable. Try a saved image.");});
                    }finally{image.close();}
                });
                CameraSelector lens=provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)?
                        CameraSelector.DEFAULT_BACK_CAMERA:CameraSelector.DEFAULT_FRONT_CAMERA;
                androidx.camera.core.Camera camera=provider.bindToLifecycle(this,lens,feed,analysis);
                info=camera.getCameraInfo();
                target.setContentDescription("Focus QR camera");
                android.graphics.PointF tap=new android.graphics.PointF();
                target.setOnClickListener(v->{
                    if(tap.x==0 && tap.y==0)tap.set(v.getWidth()/2f,v.getHeight()/2f);
                    focus(camera,target,tap.x,tap.y);
                    tap.set(0,0);
                });
                target.setOnTouchListener((v,event)->{
                    if(event.getAction()==MotionEvent.ACTION_UP){
                        tap.set(event.getX(),event.getY());
                        v.performClick();
                    }
                    return true;
                });
                target.getPreviewStreamState().observe(this,state->{
                    if(preview==target && state==PreviewView.StreamState.STREAMING)
                        status.setText("Tap to focus  ·  Keep all four corners visible");
                });
                camera.getCameraInfo().getCameraState().observe(this,s->{
                    if(preview==target && s.getError()!=null)status.setText("Camera unavailable. Close other camera apps or try a saved image.");
                });
                if(camera.getCameraInfo().hasFlashUnit()){
                    torch.setVisibility(View.VISIBLE);
                    torch.setOnClickListener(v->camera.getCameraControl().enableTorch(!v.isSelected()));
                    camera.getCameraInfo().getTorchState().observe(this,t->{
                        if(preview==target){
                            torch.setSelected(t==TorchState.ON);
                            torch.setText(t==TorchState.ON?"Turn off torch":"Turn on torch");
                        }
                    });
                }
            }catch(Exception e){status.setText("Couldn’t open the camera. Try a saved image or restart scanning.");}
        },ui::post);
    }
    Button torch;
    void focus(androidx.camera.core.Camera camera,PreviewView view,float x,float y){
        MeteringPoint point=view.getMeteringPointFactory().createPoint(x,y);
        FocusMeteringAction action=new FocusMeteringAction.Builder(point).build();
        if(camera.getCameraInfo().isFocusMeteringSupported(action))
            camera.getCameraControl().startFocusAndMetering(action);
    }
    void accept(String raw){
        Payment payment;
        try{payment=Payment.parse(raw);}
        catch(IllegalArgumentException ex){
            if(Payment.DASH_ERROR.equals(ex.getMessage()) || Payment.ENCODING_ERROR.equals(ex.getMessage())){
                status.setText(ex.getMessage());
                return;
            }
            status.setText("QR detected. Use a standard INR UPI payment QR or enter the ID manually.");
            return;
        }
        review(payment);
    }
    Bitmap readPhoto(Uri uri)throws java.io.IOException{
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        try(var stream=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(stream,null,opts);}
        if(opts.outWidth<=0||opts.outHeight<=0)throw new java.io.IOException();
        opts.inSampleSize=1;
        while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>2048)opts.inSampleSize*=2;
        opts.inJustDecodeBounds=false;
        try(var stream=getContentResolver().openInputStream(uri)){return BitmapFactory.decodeStream(stream,null,opts);}
    }
    @Override public void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=22 || result!=RESULT_OK || data==null || data.getData()==null || !home)return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme()) || importing)return;
        importing=true;
        TextView current=status;
        current.setText("Reading image on device…");
        worker.execute(()->{
            String value=null;
            try{
                Bitmap b=readPhoto(uri);
                if(b==null)throw new java.io.IOException();
                int w=b.getWidth(),h=b.getHeight();
                int[] pixels=new int[w*h];
                b.getPixels(pixels,0,w,0,0,w,h);
                b.recycle();
                value=Qr.photo(pixels,w,h);
            }catch(Exception ignored){}
            String raw=value;
            ui.post(()->{
                if(isDestroyed() || !home || current!=status)return;
                importing=false;
                if(raw!=null)accept(raw);
                else status.setText("No readable QR. Try a sharper image with a clear border.");
            });
        });
    }

    boolean home, active;
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable box(int color,int radius){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    TextView label(String s,int size,int color){
        TextView t=new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setLineSpacing(dp(2),1); t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return t;
    }
    void add(View v,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(gap); page.addView(v,p);
    }
    Button button(String s,boolean primary,View.OnClickListener action){
        Button b=new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(16);
        b.setTextColor(primary?BG:WHITE); b.setBackground(box(primary?MINT:CARD,19));
        b.setPadding(dp(12),dp(16),dp(12),dp(16)); b.setFilterTouchesWhenObscured(true); b.setOnClickListener(action); add(b,12); return b;
    }
    void screen(boolean start,String title,String subtitle){
        stopCamera(); importing=false;
        if(mySession)UssdService.cancel();
        assistButton=null;
        reviewAmount=null;
        home=start;
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(BG);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        page=new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(23),dp(20),dp(23),dp(32)); scroll.addView(page);
        setContentView(scroll);
        LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark=new ImageView(this); mark.setImageResource(R.drawable.relay);
        bar.addView(mark,dp(32),dp(32));
        bar.addView(label("  Relay",22,WHITE),new LinearLayout.LayoutParams(0,-2,1));
        TextView chip=label("●  On device",12,MINT);
        chip.setPadding(dp(12),dp(7),dp(12),dp(7)); chip.setBackground(box(0xff12382f,20));
        bar.addView(chip); add(bar,0);
        add(label(title,32,WHITE),30); add(label(subtitle,15,DIM),5);
    }
    @Override public void onCreate(Bundle state){super.onCreate(state); scan();}
    boolean allowed(){return checkSelfPermission(android.Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
    void scan(){
        screen(true,"Scan to pay","Centre a UPI QR inside the frame.");

        FrameLayout frame=new FrameLayout(this);
        frame.setBackground(box(CARD,30)); frame.setClipToOutline(true);
        int side=Math.min(dp(334),getResources().getDisplayMetrics().widthPixels-dp(46));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(side,side);
        lp.gravity=Gravity.CENTER_HORIZONTAL; lp.topMargin=dp(22); page.addView(frame,lp);
        if(allowed()){
            preview=new PreviewView(this);
            preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
            preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
            frame.addView(preview,new FrameLayout.LayoutParams(-1,-1));
        }else{
            TextView prompt=label("Camera access needed\nfor offline scanning",18,WHITE);
            prompt.setGravity(Gravity.CENTER); frame.addView(prompt);
        }
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        frame.addView(new View(this){
            @Override protected void onDraw(Canvas c){
                p.setColor(MINT);
                p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(dp(4));
                float a=getWidth()*.1f;
                for(int i=0;i<4;i++){
                    c.drawLine(a,a,a+dp(30),a,p); c.drawLine(a,a,a,a+dp(30),p);
                    c.rotate(90,getWidth()/2f,getHeight()/2f);
                }
            }
        });
        status=label(allowed()?"Opening camera…":"You can also scan a QR from a photo.",14,DIM);
        add(status,14);
        if(!allowed()) button("Enable camera",true,v->requestPermissions(new String[]{android.Manifest.permission.CAMERA},1));
        else {
            button("Turn on torch",false,v->{});
            torch=(Button)page.getChildAt(page.getChildCount()-1);
            torch.setVisibility(View.GONE);
            startCamera(preview);
        }
        button("Pay by mobile number",false,v->mobileEntry());
        button("Scan from image",allowed(),v->{
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true),22);}
            catch(ActivityNotFoundException ex){toast("No image picker available.");}
        });
        button("Enter UPI ID manually",false,v->manual());
        assistButton=button("Set up *99# assistant",false,v->{if(ready())openSettings();});
        refreshAssistant();
        Button tools=button("Scanner and test tools",false,v->{});
        int first=page.getChildCount();
        if(allowed())button("Restart camera",false,v->scan());
        button("Test *99# menus only",false,v->testMenus());
        collapse(tools,first);
        add(label("No mobile data needed. To pay via *99#, you’ll need cellular coverage and a supported bank-linked SIM.",14,DIM),20);
    }
    private void collapse(Button toggle,int first){
        LinearLayout parent=page;
        int end=parent.getChildCount();
        for(int i=first;i<end;i++)parent.getChildAt(i).setVisibility(View.GONE);
        CharSequence title=toggle.getText();
        toggle.setOnClickListener(v->{
            boolean show=parent.getChildAt(first).getVisibility()!=View.VISIBLE;
            for(int i=first;i<end;i++)parent.getChildAt(i).setVisibility(show?View.VISIBLE:View.GONE);
            toggle.setText(show?"Hide options":title);
        });
    }
    EditText field(String hint,int type){
        EditText e=new EditText(this); e.setHint(hint); e.setHintTextColor(DIM);
        e.setTextColor(WHITE); e.setTextSize(21); e.setInputType(type); e.setSingleLine();
        e.setBackground(box(CARD,18)); e.setPadding(dp(16),dp(16),dp(16),dp(16)); add(e,10);return e;
    }
    private void mobileEntry(){
        screen(false,"Pay by mobile","Use a number the recipient confirms is registered for *99# or BHIM.");
        add(label("RECIPIENT  /  INDIA  +91",12,MINT),22);
        EditText number=field("10-digit mobile number",InputType.TYPE_CLASS_PHONE);
        number.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        add(label("This starts a separate transfer. A phone number may point to a different bank account from the QR.",14,DIM),12);
        button("Review number",true,v->{
            try{review(Payment.byNumber(number.getText().toString().trim()));}
            catch(IllegalArgumentException ex){number.setError(ex.getMessage());}
        });
        button("Test mobile menu only",false,v->{
            if(!ready())return;
            new AlertDialog.Builder(this).setTitle("Test the mobile menu?")
                .setMessage("This calls *99# and chooses Send Money and Mobile No. It stops before sending any number or amount. Choose your linked SIM and cancel any remaining dialog.")
                .setNegativeButton("Back",null)
                .setPositiveButton("Test menus",(d,w)->startPhoneSession(null,null,true))
                .show().getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        });
        button("Back to scanner",false,v->scan());
    }
    void manual(){
        screen(false,"Enter UPI ID","Ask the recipient for their exact payment address.");
        EditText id=field("name@bank",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        button("Continue",true,v->{
            try{review(new Payment(id.getText().toString().trim(),""));}
            catch(IllegalArgumentException e){id.setError(e.getMessage());}
        }); button("Back to scanner",false,v->scan());
    }
    private static final int PHONE_REQUEST=42;
    private static final Uri BANK_MENU=Uri.fromParts("tel","*99#",null);
    private Button assistButton;
    EditText reviewAmount;
    private boolean mySession;
    private boolean consent(){
        return getSharedPreferences("settings",MODE_PRIVATE).getBoolean("assistConsent2",false);
    }
    private boolean callAllowed(){
        return checkSelfPermission(android.Manifest.permission.CALL_PHONE)==PackageManager.PERMISSION_GRANTED;
    }
    private void refreshAssistant(){
        if(assistButton==null)return;
        String pay="Enter amount to continue";
        if(reviewAmount!=null){
            String value=reviewAmount.getText().toString();
            try{ Payment.checkAmount(value); pay="Pay ₹"+value+" via *99#"; }
            catch(IllegalArgumentException ignored){}
        }
        String text=!consent() || !UssdService.connected()?"Set up *99# assistant":
                !callAllowed()?"Allow *99# calling":home?"Manage *99# assistant":pay;
        assistButton.setText(text);
    }
    private void setupAssistant(){
        new AlertDialog.Builder(this).setTitle("Allow *99# assistance?")
            .setMessage("Android Accessibility grants screen access and control. After you confirm a transfer, Relay reads supported phone menus and checks reply fields. It selects Send Money and the method you choose, sends your reviewed UPI ID or mobile number and amount, and skips remarks if explicitly offered.\n\nRelay uses Phone permission to call *99#. The network receives your replies. Automatic replies expire within one minute. Relay saves no transaction history. It never asks for your PIN.\n\nEnable Relay • *99# assistant in Accessibility, then return here. You can disable it there at any time or use manual dialling instead.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Agree and open settings",(d,w)->{
                getSharedPreferences("settings",MODE_PRIVATE).edit().putBoolean("assistConsent2",true).apply();
                if(!UssdService.connected())openSettings();else refreshAssistant();
            }).show();
    }
    private void openSettings(){
        try{startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));}
        catch(ActivityNotFoundException e){toast("Open Android Settings → Accessibility to manage Relay.");}
    }
    private boolean ready(){
        if(!consent() || !UssdService.connected()){setupAssistant();return false;}
        if(!callAllowed()){
            requestPermissions(new String[]{android.Manifest.permission.CALL_PHONE},PHONE_REQUEST);
            return false;
        }
        return true;
    }
    private void testMenus(){
        if(!ready())return;
        new AlertDialog.Builder(this).setTitle("Test menus without paying?")
            .setMessage("This calls *99# and selects only Send Money and UPI ID. It stops before entering a recipient and tries to close the dialog. No payment details will be sent. Do not type anything. Choose your bank-linked SIM if asked.")
            .setNegativeButton("Back",null)
            .setPositiveButton("Test menus",(dialog,which)->startPhoneSession(null))
            .show().getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
    private void startTransfer(Payment payment){
        if(payment==null || !ready())return;
        getSystemService(android.view.inputmethod.InputMethodManager.class)
            .hideSoftInputFromWindow(page.getWindowToken(),0);
        startPhoneSession(payment);
    }
    private void testAddress(String address){
        if(!ready())return;
        new AlertDialog.Builder(this).setTitle("Check ID without sending?")
            .setMessage("Relay will call *99#, select two menu options, fill the ID and compare it with the phone field. Relay then tries to cancel without submitting the ID. Do not tap Send or enter anything. Cancel any remaining dialog.")
            .setNegativeButton("Back",null)
            .setPositiveButton("Check field",(d,w)->startPhoneSession(null,address))
            .show().getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
    private void startPhoneSession(Payment payment){startPhoneSession(payment,null);}
    private void startPhoneSession(Payment payment,String checkId){startPhoneSession(payment,checkId,false);}
    private void startPhoneSession(Payment payment,String checkId,boolean mobileTest){
        if(mobileTest && (payment!=null || checkId!=null))throw new IllegalArgumentException();
        boolean test=payment==null;
        if(!active || isFinishing() || UssdService.running() || !ready())return;
        android.telecom.TelecomManager phone=getSystemService(android.telecom.TelecomManager.class);
        if(phone==null){toast("Phone service unavailable.");return;}
        if(checkId!=null)screen(false,"ID check","No recipient submission");
        else if(test)screen(false,mobileTest?"Mobile menu test":"Menu test","Stops before recipient entry");
        else screen(false,"Sending details","₹"+payment.amount+"  •  "+payment.id);
        TextView progress=label("Connecting to *99#…",18,MINT);
        progress.setPadding(dp(18),dp(18),dp(18),dp(18));
        progress.setBackground(box(CARD,20));
        progress.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(progress,24);
        if(test)add(label("Choose your bank-linked SIM if asked. Leave inputs empty. Cancel any remaining dialog.",15,WHITE),16);
        else add(label("Select your bank-linked SIM if asked. Let Relay respond to supported menus. Only enter a PIN in the bank prompt after checking the recipient and amount.",15,WHITE),16);
        if(!test)add(label("To cancel the transfer, choose Cancel in the phone dialog. Stopping Relay only stops automatic replies.",14,DIM),14);
        Button stop=button("Stop assistant",true,v->UssdService.cancel());
        Button alternative=button("Start a separate mobile transfer",false,v->mobileEntry());
        alternative.setVisibility(View.GONE);
        button("Back to scanner",false,v->scan());
        try{
            java.util.function.Consumer<String> report=message->{
                progress.setText(message);
                if(UssdService.REJECTED.equals(message))alternative.setVisibility(View.VISIBLE);
                if(!UssdService.running()){
                    mySession=false;
                    stop.setVisibility(View.GONE);
                }
            };
            mySession=mobileTest?UssdService.testMobile(report):checkId!=null?UssdService.checkField(checkId,report):test?UssdService.testMenus(report):UssdService.begin(payment,report);
            if(!mySession){
                progress.setText("Couldn’t start. Check the assistant and unlock your phone.");
                stop.setVisibility(View.GONE);
                return;
            }
            if(checkSelfPermission(android.Manifest.permission.CALL_PHONE)!=PackageManager.PERMISSION_GRANTED){
                UssdService.cancel();
                return;
            }
            phone.placeCall(BANK_MENU,new Bundle());
        }catch(RuntimeException e){
            UssdService.cancel();
            stop.setVisibility(View.GONE);
            progress.setText("Couldn’t start assistance. Check the phone menu before retrying.");
        }
    }

    void review(Payment p){
        screen(false,p.mobile?"Review mobile number":"Pay by UPI",p.mobile?
                "Check every digit with the recipient.":"Check the address before paying.");
        TextView recipient=label(p.id,21,WHITE);
        recipient.setTypeface(Typeface.MONOSPACE);
        recipient.setTextIsSelectable(true);
        if(p.id.length()>26)recipient.setTextSize(16);
        recipient.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        recipient.setPadding(dp(16),dp(14),dp(16),dp(14));
        recipient.setBackground(box(CARD,18));
        add(recipient,16);
        if(p.mobile)add(label("MOBILE NO.  ·  INDIA",13,MINT),6);
        if(p.id.contains("-"))add(label(p.id.length()+" characters  ·  No spaces  ·  Hyphen preserved",13,MINT),6);
        add(label("AMOUNT  /  INR",12,MINT),18);
        EditText amount=field("0.00",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        reviewAmount=amount;
        amount.setTextSize(34);
        amount.setTextColor(MINT);
        amount.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        amount.setText(p.amount);
        if(!p.amount.isEmpty())amount.setKeyListener(null);
        boolean sample=p.id.equalsIgnoreCase("demo@example");
        if(!sample){
            add(label(p.mobile?"Relay sends this number and the amount. Verify the bank’s recipient name and amount before entering a PIN.":"Relay fills the UPI ID and amount. Verify both in the bank prompt before entering your PIN.",14,DIM),14);
            assistButton=button("Set up *99# assistant",true,v->{
                try{
                    if(!ready())return;
                    String value=amount.getText().toString();
                    Payment.checkAmount(value);
                    startTransfer(p.withAmount(value));
                }catch(IllegalArgumentException e){amount.setError(e.getMessage());}
            });
            amount.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence v,int a,int b,int c){}
                public void onTextChanged(CharSequence v,int a,int b,int c){}
                public void afterTextChanged(android.text.Editable value){refreshAssistant();}
            });
            if(p.amount.isEmpty()){
                amount.requestFocus();
                amount.post(()->{
                    if(reviewAmount==amount && active)getSystemService(android.view.inputmethod.InputMethodManager.class)
                        .showSoftInput(amount,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                });
            }
            refreshAssistant();
            if(!p.mobile){
                add(label("Merchant order references won’t transfer.",13,DIM),12);
                button("UPI ID rejected? Use mobile number",false,v->mobileEntry());
            }else button("Change number",false,v->mobileEntry());
        }else add(label("Sample QR  ·  Calls disabled",15,MINT),16);
        Button options=sample?null:button("More options",false,v->{});
        int first=page.getChildCount();
        button("Rehearse without calling",sample,v->{
            try{
                String value=amount.getText().toString();
                Payment.checkAmount(value);
                String summary=Rehearsal.run(p.withAmount(value));
                new AlertDialog.Builder(this).setTitle("Simulated phone menus")
                    .setMessage(summary).setPositiveButton("Done",null).show();
            }catch(IllegalArgumentException e){amount.setError(e.getMessage());}
        });
        if(!sample && !p.mobile){
            button("Check ID without sending",false,v->testAddress(p.id));
            button("Use manual dialler",false,v->{
                try{Payment.checkAmount(amount.getText().toString());}
                catch(IllegalArgumentException ex){amount.setError(ex.getMessage());return;}
                new AlertDialog.Builder(this).setTitle("Dial *99# manually")
                    .setMessage("Choose Send Money, then UPI ID. Type the recipient ID and amount yourself. Verify both in the bank prompt before entering your PIN.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Open dialler",(d,w)->{
                        try{startActivity(new Intent(Intent.ACTION_DIAL,BANK_MENU));}
                        catch(ActivityNotFoundException e){toast("No phone dialler available.");}
                    }).show();
            });
            button("Copy UPI ID",false,v->{
                ClipData data=ClipData.newPlainText("UPI ID",p.id);
                PersistableBundle extras=new PersistableBundle();
                extras.putBoolean("android.content.extra.IS_SENSITIVE",true);
                data.getDescription().setExtras(extras);
                getSystemService(ClipboardManager.class).setPrimaryClip(data);
                if(Build.VERSION.SDK_INT<33)toast("UPI ID copied");
            });
        }
        if(options!=null)collapse(options,first);
        button("Start over",false,v->scan());
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override public void onRequestPermissionsResult(int n,String[] p,int[] g){
        super.onRequestPermissionsResult(n,p,g);
        if(n==PHONE_REQUEST){
            refreshAssistant();
            toast(callAllowed()?"Ready. Review the transfer to start.":"Phone permission unavailable. Use manual dialling.");
            return;
        }
        if(n!=1)return;
        scan();
        if(!allowed())toast("You can enable Camera in Settings or enter a UPI ID.");
    }
    @Override protected void onResume(){super.onResume();active=true;refreshAssistant();ui.postDelayed(this::refreshAssistant,500);}
    @Override protected void onPause(){active=false;super.onPause();}
    @Override protected void onDestroy(){if(mySession)UssdService.cancel();stopCamera(); worker.shutdownNow();super.onDestroy();}
    @Override public void onBackPressed(){if(home)super.onBackPressed();else scan();}
}
