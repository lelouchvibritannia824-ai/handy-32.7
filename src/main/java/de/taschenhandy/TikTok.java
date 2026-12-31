package de.taschenhandy;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TikTok ueber den installierten Edge/Chrome: Das Fenster liegt ausserhalb des Bildschirms,
 * sein Bild kommt ueber die DevTools-Schnittstelle ins Handy, der Ton direkt vom Browser.
 */
public final class TikTok {
    private int W = 600, H = 900; // breit genug, damit TikTok nichts abschneidet
    private final Identifier ID;
    private final String name, url;
    public static final TikTok TT = new TikTok("tiktok", "https://www.tiktok.com/foryou"),
            YT = new TikTok("youtube", "https://www.youtube.com/");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private final AtomicBoolean DRAWING = new AtomicBoolean();

    private volatile int session; // zaehlt hoch, alte Verbindungen werden dann ignoriert
    private volatile WebSocket socket;
    private volatile Process browser;
    private CompletableFuture<?> queue = CompletableFuture.completedFuture(null);
    private DynamicTexture texture;
    private boolean running, hooked, frame;
    private int ticks, nextId;
    public volatile String status = "";

    private TikTok(String name, String url) {
        this.name = name;
        this.url = url;
        ID = Identifier.fromNamespaceAndPath("taschenhandy", "web_" + name);
    }

    public static TikTok current() { return Phone.view == Phone.View.YOUTUBE ? YT : TT; }

    private int width = 2, height = 3;
    private volatile int windowRequest = -1, windowId = -1;
    private volatile int viewW = 600, viewH = 900; // sichtbare Seite laut Browser, fuer Klicks

    /** Fehlerbild erkennen und an derselben Stelle neu laden (hoechstens 3 Mal pro Video). */
    private static final String RELOAD = "(()=>{const u=new URL(location.href),id=u.searchParams.get('v');if(!id)return;"
            + "const v=document.querySelector('video'),e=document.querySelector('.ytp-error');"
            + "if(v&&!v.paused&&v.currentTime>3){const c=document.createElement('canvas');c.width=16;c.height=9;const x=c.getContext('2d');"
            + "x.drawImage(v,0,0,16,9);const dark=v.videoWidth===0||!x.getImageData(0,0,16,9).data.some((d,i)=>i%4<3&&d>8);"
            + "window.thBlack=dark?(window.thBlack||0)+1:0}const broken=!!(e&&e.offsetParent);"
            + "if(!broken&&v&&v.currentTime>1)sessionStorage['t'+id]=Math.floor(v.currentTime);"
            + "if(!broken&&!(window.thBlack>=3))return;window.thBlack=0;"
            + "const n=+(sessionStorage['n'+id]||0);if(n>=3)return;sessionStorage['n'+id]=n+1;"
            + "u.searchParams.set('t',(sessionStorage['t'+id]||0)+'s');location.replace(u)})()";

    /** Bei einem Video fuellt nur der Player das Handy; echtes Vollbild bleibt gesperrt. Meldet [tippt, Video offen]. */
    private static final String PAGE = "(()=>{const full=FULL;if(!window.thFull){window.thFull=1;"
            + "const s=document.createElement('style');s.textContent='html.th{overflow:hidden!important}html.th ::-webkit-scrollbar{display:none}"
            + "html.th body{visibility:hidden!important}html.th #movie_player{visibility:visible!important}"
            + "html.th #masthead-container,html.th #secondary,html.th #below,html.th #chat{display:none!important}"
            + "html.th #movie_player{position:fixed!important;left:0;top:0;width:100vw!important;height:100vh!important;z-index:99999;background:#000}"
            + "html.th #movie_player .html5-video-container{width:100%!important;height:100%!important}"
            + "html.th video{width:100%!important;height:100%!important;left:0!important;top:0!important;object-fit:contain}';document.documentElement.appendChild(s);"
            + "addEventListener('click',e=>{if(e.target.closest&&e.target.closest('.ytp-fullscreen-button')){"
            + "e.preventDefault();e.stopImmediatePropagation();window.thReq=1}},true);"
            + "const fs=function(){window.thReq=1;return Promise.resolve()};Element.prototype.requestFullscreen=fs;"
            + "Element.prototype.webkitRequestFullscreen=fs;Element.prototype.webkitRequestFullScreen=fs;"
            + "addEventListener('play',e=>{if(window.thVol!==undefined)e.target.volume=window.thVol},true)}"
            + "const watch=location.pathname==='/watch',h=document.documentElement;"
            + "if(h.classList.contains('th')!==(watch&&full)){h.classList.toggle('th',watch&&full);dispatchEvent(new Event('resize'))}"
            + "const p=document.getElementById('movie_player');if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange('large','large');"
            + "const a=document.activeElement;const req=!!window.thReq;window.thReq=0;"
            + "return [!!a&&(a.tagName==='INPUT'||a.tagName==='TEXTAREA'||a.isContentEditable),watch,location.pathname!=='/',req,location.href]})()";

    public volatile boolean writing, watching; // Suchfeld aktiv / Video offen
    private volatile int pageRequest = -1;

    public volatile boolean deep; // nicht auf der Startseite
    public boolean full;
    private boolean wideBefore;

    /** Eine Seite zurueck, z. B. vom Video zu den Suchergebnissen. */
    public volatile String href = "";
    private String pending; // Seite, die geoeffnet werden soll, sobald der Browser da ist

    void open(String address) { pending = address; }

    private void navigate() {
        if (pending == null) return;
        JsonObject p = new JsonObject();
        p.addProperty("url", pending);
        if (send("Page.navigate", p) >= 0) pending = null;
    }

    /** Schwarzes Bild: Seite neu laden, an derselben Sekunde weiter. */
    public void reloadHere() {
        evaluate("(()=>{const u=new URL(location.href),v=document.querySelector('#movie_player video')||document.querySelector('video');"
                + "if(v&&v.currentTime>1)u.searchParams.set('t',Math.floor(v.currentTime)+'s');location.replace(u)})()");
    }

    public void goBack() {
        watching = false;
        evaluate("location.pathname!=='/'&&(history.length>1?history.back():location.assign('/'))");
    }

    /** Vollbild: Handy quer, nur das Video. */
    public void toggleFull() {
        full = !full;
        if (full) {
            wideBefore = Handy.wide;
            Handy.wide = true;
        } else Handy.wide = wideBefore;
        poll();
        if (running) resize();
    }

    /** TikTok: nur melden, ob gerade in ein Feld (Suche) getippt wird. */
    private static final String TYPING = "(()=>{const a=document.activeElement;"
            + "return [!!a&&(a.tagName==='INPUT'||a.tagName==='TEXTAREA'||a.isContentEditable),false,false,false]})()";

    /** Mitte des Ueberspringen-Knopfs oder null. */
    private static final String AD = "(()=>{const b=document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern');"
            + "if(!b)return null;const r=b.getBoundingClientRect();return r.width>0?[r.x+r.width/2,r.y+r.height/2]:null})()";
    private volatile int adRequest = -1;

    public void togglePause() {
        String video = this == YT ? "document.querySelector('#movie_player video')"
                : "[...document.querySelectorAll('video')].find(v=>{const r=v.getBoundingClientRect();return r.top<innerHeight/2&&r.bottom>innerHeight/2})";
        evaluate("(()=>{const v=" + video + ";if(v){v.paused?v.play():v.pause()}})()");
    }

    private void poll() {
        JsonObject page = new JsonObject();
        page.addProperty("expression", this == YT ? PAGE.replace("FULL", String.valueOf(full || Handy.wide)) : TYPING);
        page.addProperty("returnByValue", true);
        pageRequest = send("Runtime.evaluate", page);
    }


    public Identifier image() { return frame ? ID : null; }
    public int width() { return width; }
    public int height() { return height; }

    public void tick(Minecraft mc) {
        boolean wanted = Phone.view == (this == YT ? Phone.View.YOUTUBE : Phone.View.TIKTOK) && Handy.mode != Handy.Mode.CLOSED && Handy.mode != Handy.Mode.CAMERA;
        if (full && !wanted) toggleFull();
        if (wanted && !running) start(mc);
        else if (!wanted && running) pause();
        else if (!wanted && socket != null && ++ticks % 40 == 0) silence(); // bleibt still im Hintergrund
        // Lautstaerke der Seitentasten auf das Video uebertragen
        else if (running && ++ticks % 10 == 0) {
            navigate();
            poll();
            if (this == YT) {
                if (ticks % 100 == 0) evaluate(RELOAD);
                if (Notes.skipAds()) {
                    JsonObject ad = new JsonObject();
                    ad.addProperty("expression", AD);
                    ad.addProperty("returnByValue", true);
                    adRequest = send("Runtime.evaluate", ad);
                }
            }
            sound(false); // YouTube und Werbung stellen die Lautstaerke sonst selbst um
            resize();
        }
    }

    private void sound(boolean play) {
        double volume = Music.level() / 10.0 * 0.5
                * Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
        // YouTube: immer der Player; TikTok: das Video in der Mitte
        String pick = this == YT
                ? "const l=[document.querySelector('#movie_player video')||document.querySelector('video')];"
                : "const l=[...document.querySelectorAll('video')].filter(v=>{const r=v.getBoundingClientRect();"
                        + "return r.height>0&&r.top<innerHeight/2&&r.bottom>innerHeight/2});";
        evaluate("(()=>{window.thVol=" + volume + ";" + pick
                + "document.querySelectorAll('video').forEach(v=>{if(!l.includes(v))v.muted=true});"
                + "l.forEach(v=>{if(!v)return;v.muted=" + (this == YT && Notes.skipAds()) + "&&!!document.querySelector('#movie_player.ad-showing');v.volume=window.thVol;" + (play ? "v.play()" : "") + "})})()");
    }

    private void resize() {
        int w = full ? 1280 : Handy.wide ? 900 : 600, h = full ? 720 : Handy.wide ? 600 : 900;
        if (W == w && H == h) return;
        W = w;
        H = h;
        metrics();
        send("Page.stopScreencast", new JsonObject());
        cast();
    }

    private void metrics() {
        if (this == YT) { // keine vorgetaeuschte Groesse, sondern das echte Fenster anpassen
            if (windowId < 0) return;
            JsonObject bounds = new JsonObject();
            bounds.addProperty("width", W);
            bounds.addProperty("height", H);
            JsonObject window = new JsonObject();
            window.addProperty("windowId", windowId);
            window.add("bounds", bounds);
            send("Browser.setWindowBounds", window);
            return;
        }
        JsonObject size = new JsonObject();
        size.addProperty("width", W);
        size.addProperty("height", H);
        size.addProperty("deviceScaleFactor", density());
        size.addProperty("mobile", false);
        send("Emulation.setDeviceMetricsOverride", size);
    }

    static Path findBrowser() {
        for (String variable : List.of("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA")) {
            String root = System.getenv(variable);
            if (root == null) continue;
            for (String exe : List.of("Microsoft/Edge/Application/msedge.exe", "Google/Chrome/Application/chrome.exe")) {
                Path path = Path.of(root, exe);
                if (Files.isRegularFile(path)) return path;
            }
        }
        return null;
    }

    private void start(Minecraft mc) {
        running = true;
        Music.stop();
        WebSocket open = socket;
        if (open != null && !open.isOutputClosed()) { // Fenster laeuft noch: weiterbenutzen
            cast();
            sound(true);
            return;
        }
        close();
        frame = false;
        int mine = ++session;
        Path exe = findBrowser();
        if (exe == null) {
            status = L.t("Edge/Chrome fehlt", "Edge/Chrome missing");
            return;
        }
        status = L.t("Laedt...", "Loading...");
        if (!hooked) {
            hooked = true;
            Runtime.getRuntime().addShutdownHook(new Thread(this::stop));
        }
        Path profile = mc.gameDirectory.toPath().resolve("config").resolve("taschenhandy-" + name).toAbsolutePath();
        Thread thread = new Thread(() -> {
            try {
                Path portFile = profile.resolve("DevToolsActivePort");
                Files.createDirectories(profile);
                Files.deleteIfExists(portFile);
                Process p = new ProcessBuilder(exe.toString(), "--remote-debugging-port=0", "--user-data-dir=" + profile,
                        "--no-first-run", "--no-default-browser-check", "--window-position=-32000,-32000",
                        "--window-size=" + W + "," + H, "--autoplay-policy=no-user-gesture-required",
                        "--disable-backgrounding-occluded-windows", "--disable-renderer-backgrounding",
                        "--disable-background-timer-throttling", "--disable-features=CalculateNativeWinOcclusion",
                        // Video normal ins Bild zeichnen statt als eigene Grafikkarten-Ebene (sonst schwarz)
                        "--disable-gpu", "--force-device-scale-factor=" + density(), "--disable-accelerated-video-decode", "--disable-direct-composition-video-overlays",
                        "--app=" + url)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
                if (mine != session) { p.destroy(); return; }
                browser = p;
                String page = null;
                for (int i = 0; i < 60 && page == null && mine == session; i++) {
                    Thread.sleep(250);
                    if (Files.exists(portFile)) page = findPage(Files.readAllLines(portFile).get(0).trim());
                }
                if (mine != session) return;
                if (page == null) throw new IllegalStateException("keine Verbindung zum Browser");
                WebSocket ws = HTTP.newWebSocketBuilder().buildAsync(URI.create(page), new Frames(mine)).get(10, TimeUnit.SECONDS);
                if (mine != session) { ws.abort(); return; }
                socket = ws;
                windowId = -1;
                if (this == YT) windowRequest = send("Browser.getWindowForTarget", new JsonObject());
                else metrics();
                send("Page.enable", new JsonObject());
                cast();
            } catch (Exception e) {
                System.err.println("Taschenhandy TikTok: " + e);
                if (mine == session) status = L.t("TikTok startet nicht", "TikTok failed to start");
            }
        }, "taschenhandy-tiktok");
        thread.setDaemon(true);
        thread.start();
    }

    private String findPage(String port) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/json/list")).build();
        String body = HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body();
        for (JsonElement e : JsonParser.parseString(body).getAsJsonArray()) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("type").getAsString().equals("page") && o.get("url").getAsString().contains(name + ".com"))
                return o.get("webSocketDebuggerUrl").getAsString();
        }
        return null;
    }

    private double density() { return this == TT ? 1.5 : 1; }

    private void cast() {
        JsonObject cast = new JsonObject();
        cast.addProperty("format", "jpeg");
        cast.addProperty("quality", this == TT ? 70 : 60);
        cast.addProperty("maxWidth", (int) (this == YT ? Math.min(W, 640) : W * density()));
        cast.addProperty("maxHeight", (int) (this == YT ? Math.min(H, 640) : H * density()));
        cast.addProperty("everyNthFrame", this == TT ? 3 : 2);
        send("Page.startScreencast", cast);
    }

    private void evaluate(String script) {
        JsonObject p = new JsonObject();
        p.addProperty("expression", script);
        send("Runtime.evaluate", p);
    }

    private void silence() {
        evaluate("document.querySelectorAll('video').forEach(v=>{v.muted=true;v.pause()})");
    }

    /** App verlassen: anhalten, das Fenster bleibt fuer das naechste Mal offen. */
    public void pause() {
        if (!running) return;
        running = false;
        writing = false;
        silence();
        send("Page.stopScreencast", new JsonObject());
    }

    /** Browser wirklich schliessen (Spiel wird beendet). */
    public void stop() {
        running = false;
        close();
    }

    private void close() {
        send("Browser.close", new JsonObject());
        session++;
        socket = null;
        Process p = browser;
        browser = null;
        if (p != null) {
            try {
                if (!p.waitFor(1, TimeUnit.SECONDS)) p.destroyForcibly();
            } catch (InterruptedException e) {
                p.destroyForcibly();
            }
        }
        frame = false;
        status = "";
    }

    /** WebSocket erlaubt nur eine Sendung zur Zeit, daher nacheinander. */
    private synchronized int send(String method, JsonObject params) {
        WebSocket ws = socket;
        if (ws == null) return -1;
        JsonObject message = new JsonObject();
        message.addProperty("id", ++nextId);
        message.addProperty("method", method);
        message.add("params", params);
        queue = queue.handle((a, b) -> null).thenCompose(x -> ws.sendText(message.toString(), true));
        return nextId;
    }

    /** Mausrad: naechstes oder vorheriges Video (Pfeiltasten der Website). */
    public void scroll(int step) {
        if (this == YT) { // YouTube: Seite scrollen
            evaluate("window.scrollBy(0," + step * 300 + ")");
            return;
        }
        String key = step > 0 ? "ArrowDown" : "ArrowUp";
        for (String type : List.of("keyDown", "keyUp")) {
            JsonObject p = new JsonObject();
            p.addProperty("type", type);
            p.addProperty("key", key);
            p.addProperty("code", key);
            p.addProperty("windowsVirtualKeyCode", step > 0 ? 40 : 38);
            send("Input.dispatchKeyEvent", p);
        }
    }

    /** Tippen im grossen Handy (YouTube-Suche). */
    public void type(String chars) {
        JsonObject p = new JsonObject();
        p.addProperty("text", chars);
        send("Input.insertText", p);
    }

    public void press(String key, int code) {
        for (String type : List.of("keyDown", "keyUp")) {
            JsonObject p = new JsonObject();
            p.addProperty("type", type);
            p.addProperty("key", key);
            p.addProperty("windowsVirtualKeyCode", code);
            if (code == 13 && type.equals("keyDown")) p.addProperty("text", "\r");
            send("Input.dispatchKeyEvent", p);
        }
    }

    /** Echter Mausklick an Seitenkoordinaten. */
    private void tap(double x, double y) {
        for (String type : List.of("mousePressed", "mouseReleased")) {
            JsonObject p = new JsonObject();
            p.addProperty("type", type);
            p.addProperty("x", x);
            p.addProperty("y", y);
            p.addProperty("button", "left");
            p.addProperty("clickCount", 1);
            send("Input.dispatchMouseEvent", p);
        }
    }

    /** Klick an die Stelle (0..1), damit sich auch Hinweisfenster schliessen lassen. */
    public void click(double x, double y) {
        for (String type : List.of("mousePressed", "mouseReleased")) {
            JsonObject p = new JsonObject();
            p.addProperty("type", type);
            p.addProperty("x", x * viewW);
            p.addProperty("y", y * viewH);
            p.addProperty("button", "left");
            p.addProperty("clickCount", 1);
            send("Input.dispatchMouseEvent", p);
        }
    }

    private final class Frames implements WebSocket.Listener {
        private final StringBuilder text = new StringBuilder();
        private final int mine;

        Frames(int mine) { this.mine = mine; }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                String message = text.toString();
                text.setLength(0);
                try {
                    handle(message);
                } catch (Exception e) {
                    System.err.println("Taschenhandy TikTok: " + e);
                }
            }
            ws.request(1);
            return null;
        }

        private void handle(String message) throws Exception {
            JsonObject o = JsonParser.parseString(message).getAsJsonObject();
            if (mine != session) return;
            if (o.has("id") && o.get("id").getAsInt() == windowRequest && o.has("result")) {
                windowId = o.getAsJsonObject("result").get("windowId").getAsInt();
                metrics();
                return;
            }
            if (o.has("id") && o.get("id").getAsInt() == adRequest && o.has("result")) {
                JsonElement value = o.getAsJsonObject("result").getAsJsonObject("result").get("value");
                if (value != null && value.isJsonArray())
                    tap(value.getAsJsonArray().get(0).getAsDouble(), value.getAsJsonArray().get(1).getAsDouble());
                return;
            }
            if (o.has("id") && o.get("id").getAsInt() == pageRequest && o.has("result")) {
                JsonElement value = o.getAsJsonObject("result").getAsJsonObject("result").get("value");
                if (value != null && value.isJsonArray()) {
                    writing = value.getAsJsonArray().get(0).getAsBoolean();
                    watching = value.getAsJsonArray().get(1).getAsBoolean();
                    if (value.getAsJsonArray().size() > 4) href = value.getAsJsonArray().get(4).getAsString();
                    deep = value.getAsJsonArray().get(2).getAsBoolean();
                    boolean button = value.getAsJsonArray().get(3).getAsBoolean(); // YouTube-Vollbildknopf
                    Minecraft.getInstance().execute(() -> {
                        if (button || full && !watching) toggleFull();
                    });
                }
                return;
            }
            if (!o.has("method") || !o.get("method").getAsString().equals("Page.screencastFrame")) return;
            JsonObject params = o.getAsJsonObject("params");
            JsonObject ack = new JsonObject();
            ack.add("sessionId", params.get("sessionId"));
            send("Page.screencastFrameAck", ack);
            JsonObject size = params.getAsJsonObject("metadata");
            viewW = size.get("deviceWidth").getAsInt();
            viewH = size.get("deviceHeight").getAsInt();
            if (!DRAWING.compareAndSet(false, true)) return; // Spiel ist noch beim letzten Bild
            BufferedImage picture = null;
            try {
                picture = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(params.get("data").getAsString())));
            } finally {
                if (picture == null) DRAWING.set(false);
            }
            if (picture == null) return;
            int w = picture.getWidth(), h = picture.getHeight();
            NativeImage image = new NativeImage(w, h, false); // Pixel im Hintergrund umfuellen
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) image.setPixel(x, y, picture.getRGB(x, y) | 0xFF000000);
            }
            Minecraft.getInstance().execute(() -> {
                try {
                    if (mine == session) show(image);
                    else image.close();
                } finally {
                    DRAWING.set(false);
                }
            });
        }
    }

    private void show(NativeImage image) {
        int w = image.getWidth(), h = image.getHeight();
        if (texture == null || texture.getPixels().getWidth() != w || texture.getPixels().getHeight() != h) {
            texture = new Smooth(() -> "taschenhandy_web", image);
            Minecraft.getInstance().getTextureManager().register(ID, texture);
        } else {
            texture.getPixels().copyFrom(image);
            image.close();
        }
        texture.upload();
        width = w;
        height = h;
        frame = true;
        status = "";
    }
}
