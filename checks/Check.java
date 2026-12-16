package in.relay.scan;
import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.*;
class Check {
    public static void main(String[] args) throws Exception {
        for(String dash:new String[]{"-","%2D","%2d"}){
            String payload="upi://pay?pa=Shop"+dash+"12"+dash+"A.b_c%40demo-bank&cu=INR";
            String expected="Shop-12-A.b_c@demo-bank";
            BitMatrix image=new QRCodeWriter().encode(payload,BarcodeFormat.QR_CODE,420,420);
            int[] pixels=new int[420*420];
            for(int n=0;n<pixels.length;n++)pixels[n]=image.get(n%420,n/420)?0:0xffffff;
            Payment decoded=Payment.parse(Qr.photo(pixels,420,420));
            if(!expected.equals(decoded.id))throw new AssertionError("QR hyphen");
            MenuFlow f=new MenuFlow(new Payment(decoded.id,"10"),0);
            f.next(Rehearsal.HOME,1,100);
            f.next(Rehearsal.METHOD,2,200);
            if(!expected.equals(f.next("Enter UPI ID.\nOr 00.Back",3,300)))throw new AssertionError("ID reply");
            if(!"10".equals(f.next("UPI ID: "+expected+"\nEnter amount in Rs.",4,400)))throw new AssertionError("echo");
        }
        for(String dash:new String[]{"%E2%80%93","%E2%80%91","%252D","%E2%88%92"}){
            try{Payment.parse("upi://pay?pa=a"+dash+"b@demo");throw new AssertionError("ambiguous ID");}
            catch(IllegalArgumentException expected){}
        }
        System.out.println("Hyphen QR round trips, exact menu replies and malformed dash tests passed");
        String uri="upi://pay?pa=demo%40example&am=42.50&cu=INR";
        BitMatrix qr=new QRCodeWriter().encode(uri,BarcodeFormat.QR_CODE,360,360);
        int[] rgb=new int[360*360];
        for(int i=0;i<rgb.length;i++) rgb[i]=qr.get(i%360,i/360)?0:0xffffff;
        Payment p=Payment.parse(new QRCodeReader().decode(new BinaryBitmap(
            new HybridBinarizer(new RGBLuminanceSource(360,360,rgb)))).getText());
        if(!p.id.equals("demo@example") || !p.amount.equals("42.50")) throw new AssertionError();
        if(!Payment.parse("upi://pay?pa=test@demo").amount.isEmpty())throw new AssertionError();
        for(String bad:new String[]{"tel:*99#","https://example.org","upi://pay?pa=x@y&PA=a@b",
                "upi://pay?pa=x@y&mam=50","upi://pay?pa=x@y&am=-1","upi://pay?pa=x@y&am=1.234",
                "upi://pay?pa=x@y&cu=USD","upi://pay?pa=x%23@y","upi://pay?pa=x%0A@y","upi://pay?pa=%zz"}){
            try {Payment.parse(bad);throw new AssertionError(bad);}catch(IllegalArgumentException expected){}
        }
        for(String extra:new String[]{"&am=", "&am=0", "&am=0.00&mam=0", "&mam="})
            if(!Payment.parse("UPI://PAY?pa=test@demo"+extra).amount.isEmpty())throw new AssertionError();
        try{ Payment.checkAmount("0"); throw new AssertionError(); }catch(IllegalArgumentException expected){}
        if(!uri.equals(Qr.photo(rgb,360,360)))throw new AssertionError("photo");
        if(Qr.photo(new int[40000],200,200)!=null)throw new AssertionError("blank");
        for(int rotation=0;rotation<4;rotation++)for(int pixelStride:new int[]{1,2})for(boolean invert:new boolean[]{false,true}){
            int w=1280,h=720,row=w*pixelStride+32;
            var buf=java.nio.ByteBuffer.allocateDirect(row*h+9);
            buf.position(9);
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                int u=x-460,v=y-180;
                for(int i=0;i<rotation;i++){int tmp=u;u=359-v;v=tmp;}
                boolean black=u>=0&&v>=0&&u<360&&v<360&&qr.get(u,v);
                buf.put(9+y*row+x*pixelStride,(byte)((black^invert)?24:215));
            }
            if(!uri.equals(Qr.camera(buf,w,h,row,pixelStride)))throw new AssertionError("Y plane");
        }
        System.out.println("16 padded camera frames, image, blank, open amounts and rejection tests passed");
    }
}
