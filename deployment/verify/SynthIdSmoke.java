import com.google.gson.JsonParser;
import com.kami.qqbot.SynthIdRelated.SynthIdApi;
public class SynthIdSmoke {
  static void check(String json, boolean expected) throws Exception {
    boolean actual=SynthIdApi.detected(JsonParser.parseString(json).getAsJsonObject());
    if(actual!=expected) throw new AssertionError(json);
  }
  public static void main(String[] args) throws Exception {
    check("{\"results\":[{\"type\":\"synthid\",\"outcome\":\"detected\"}]}",true);
    check("{\"results\":[{\"type\":\"synthid\",\"outcome\":\"not_detected\"}]}",false);
    check("{\"results\":[{\"type\":\"c2pa\",\"outcome\":\"detected\"},{\"type\":\"synthid\",\"outcome\":\"not_detected\"}]}",false);
    check("{\"results\":[{\"type\":\"c2pa\",\"outcome\":\"not_detected\"},{\"type\":\"synthid\",\"outcome\":\"detected\"}]}",true);
    for(String json:new String[]{"{}","{\"results\":[]}","{\"results\":[{\"type\":\"c2pa\",\"outcome\":\"detected\"}]}","{\"results\":[{\"type\":\"synthid\",\"outcome\":\"unknown\"}]}"}) {
      try { SynthIdApi.detected(JsonParser.parseString(json).getAsJsonObject()); throw new AssertionError("Missing failure"); }
      catch(java.io.IOException expected) {}
    }
    for (String bad : new String[]{"fake\nsecret", "错误密钥"}) {
      try { new SynthIdApi(bad); throw new AssertionError("Invalid key accepted"); }
      catch(IllegalArgumentException expected) {
        if(expected.getMessage().contains(bad)) throw new AssertionError("Key leaked");
      }
    }
    System.out.println("PASS: 8 result cases + 2 key safety cases; no network requests");
  }
}
