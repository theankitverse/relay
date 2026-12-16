package in.relay.scan;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.nio.ByteBuffer;
import java.util.Collections;

final class Qr {
    static String camera(ByteBuffer buffer,int width,int height,int rowStride,int pixelStride){
        byte[] y=new byte[width*height];
        int start=buffer.position();
        for(int row=0;row<height;row++){
            int offset=start+row*rowStride;
            if(pixelStride==1){
                buffer.position(offset);
                buffer.get(y,row*width,width);
            }else{
                for(int x=0;x<width;x++)y[row*width+x]=buffer.get(offset+x*pixelStride);
            }
        }
        return decode(new PlanarYUVLuminanceSource(y,width,height,0,0,width,height,false));
    }
    static String photo(int[] pixels,int w,int h){
        return decode(new RGBLuminanceSource(w,h,pixels));
    }
    private static String decode(LuminanceSource src){
        int w=src.getWidth(),h=src.getHeight(),side=Math.min(w,h);
        LuminanceSource square=src.crop((w-side)/2,(h-side)/2,side,side);
        for(LuminanceSource region:new LuminanceSource[]{square,src}){
            for(int i=0;i<2;i++){
                try{
                    BinaryBitmap bitmap=new BinaryBitmap(new HybridBinarizer(i==0?region:region.invert()));
                    return new QRCodeReader().decode(bitmap,Collections.singletonMap(DecodeHintType.TRY_HARDER,true)).getText();
                }catch(ReaderException ignored){}
            }
            if(w==h)break;
        }
        return null;
    }
}
