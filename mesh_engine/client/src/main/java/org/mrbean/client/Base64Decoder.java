package org.mrbean.client;

/** Standard (RFC 4648) base64 decoding; java.util.Base64 needs Android API 26 and the engine supports API 23. */
final class Base64Decoder {
    private Base64Decoder() { }
    static byte[] decode(String text) {
        String s=text.replace("\n","").replace("\r","");
        if(s.length()%4!=0) throw new IllegalArgumentException("BASE64_LENGTH");
        int padding=s.endsWith("==")?2:s.endsWith("=")?1:0; byte[] out=new byte[s.length()/4*3-padding]; int o=0;
        for(int i=0;i<s.length();i+=4) {
            boolean last=i+4==s.length(); int n=0;
            for(int j=0;j<4;j++) { char c=s.charAt(i+j); if(c=='='&&!(last&&j>=4-padding)) throw new IllegalArgumentException("BASE64_PADDING"); n=n<<6|(c=='='?0:value(c)); }
            int bytes=last?3-padding:3; for(int k=0;k<bytes;k++) out[o++]=(byte)(n>>(16-8*k));
        }
        return out;
    }
    private static int value(char c) {
        if(c>='A'&&c<='Z') return c-'A'; if(c>='a'&&c<='z') return c-'a'+26; if(c>='0'&&c<='9') return c-'0'+52;
        if(c=='+') return 62; if(c=='/') return 63; throw new IllegalArgumentException("BASE64_CHARACTER");
    }
}
