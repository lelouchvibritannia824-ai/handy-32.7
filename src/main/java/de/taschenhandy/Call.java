package de.taschenhandy;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Sprachanruf und FaceTime. Ein unsichtbares Edge/Chrome-Fenster fuehrt die Verbindung (WebRTC),
 * Supabase (anrufe.sql) vermittelt nur, Ton und Bild laufen ueber einen TURN-Server (keine IP beim Gegenueber). Das Mikrofon laeuft nur waehrend eines Anrufs.
 */
public final class Call {
    private static final Identifier REMOTE = Identifier.fromNamespaceAndPath("taschenhandy", "call_remote");
    /** Sparsam, Normal, Scharf: {lange Seite, kurze Seite, Bilder pro Sekunde, Bit pro Sekunde} */
    private static final int[][] LEVELS = {{640, 344, 12, 800_000}, {960, 516, 15, 1_800_000}, {1280, 688, 20, 3_000_000}};
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> daemon(r));
    private static final Map<Integer, Consumer<JsonElement>> WAITING = new ConcurrentHashMap<>();
    private static final AtomicBoolean sending = new AtomicBoolean(), receiving = new AtomicBoolean();

    private static volatile Process browser;
    private static volatile WebSocket socket;
    private static volatile int session;
    private static CompletableFuture<?> chain = CompletableFuture.completedFuture(null);
    private static int ids, ticks, quality = -1;
    private static long id, lastSent, lastPulled;
    private static boolean muted, hooked, answered, camera, polling;
    private static String offer = "";
    private static DynamicTexture texture;
    private static int width, height;
    public static String state = "";

    private Call() {}

    private static Thread daemon(Runnable r) {
        Thread t = new Thread(r, "taschenhandy-anruf");
        t.setDaemon(true);
        return t;
    }

    // ---------- Einstellung ----------

    private static Path config(String name) {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(name).toAbsolutePath();
    }

    public static int quality() {
        if (quality < 0) {
            quality = 1;
            try {
                quality = Math.floorMod(Integer.parseInt(Files.readString(config("taschenhandy-facetime.txt")).trim()), 3);
            } catch (IOException | NumberFormatException e) {
                // noch nie gespeichert: Normal
            }
        }
        return quality;
    }

    public static String qualityName() {
        return switch (quality()) {
            case 0 -> L.t("Sparsam", "Low");
            case 1 -> "Normal";
            default -> L.t("Scharf", "Sharp");
        };
    }

    public static void nextQuality() {
        quality = (quality() + 1) % 3;
        try {
            Files.writeString(config("taschenhandy-facetime.txt"), String.valueOf(quality));
        } catch (IOException e) {
            System.err.println("Taschenhandy: " + e);
        }
    }

    public static boolean muted() { return muted; }
    public static Identifier remote() { return texture == null ? null : REMOTE; }
    public static int remoteWidth() { return Math.max(1, width); }
    public static int remoteHeight() { return Math.max(1, height); }
    private static boolean connected() { return Net.call != null && Net.call.accepted(); }

    // ---------- Ablauf ----------

    private static JsonObject body() {
        JsonObject b = new JsonObject();
        b.addProperty("p_id", id);
        return b;
    }

    public static void start(String to) {
        if (Net.call != null || !Net.linked()) return;
        id = 0;
        muted = answered = false;
        Net.call = new Net.Call("", Net.name(to), "", false, false, System.currentTimeMillis());
        int mine = launch();
        relay(mine, ice -> run("offer(" + LEVELS[quality()][3] + "," + ice + ")", sdp -> {
            JsonObject b = new JsonObject();
            b.addProperty("p_to", to);
            b.addProperty("p_offer", sdp.getAsString());
            Net.rpc("call_start", b, (status, res) -> {
                if (status != 200) {
                    fail(status == 404 ? L.t("anrufe.sql fehlt", "anrufe.sql missing") : L.t("Besetzt oder Fehler ", "Busy or error ") + status);
                    return;
                }
                id = res.getAsLong();
                if (mine != session) Net.rpc("call_end", body(), (s, r) -> {}); // schon aufgelegt
            });
        }, mine));
    }

    public static void answer(boolean accept) {
        Net.Call c = Net.call;
        if (c == null) return;
        if (!accept) {
            hangUp();
            return;
        }
        if (!c.incoming() || answered) return;
        answered = true;
        state = L.t("Verbinde...", "Connecting...");
        int mine = launch();
        relay(mine, ice -> run("answer(" + LEVELS[quality()][3] + "," + ice + "," + new Gson().toJson(offer) + ")", sdp -> {
            JsonObject b = body();
            b.addProperty("p_answer", sdp.getAsString());
            Net.rpc("call_answer", b, (status, res) -> {
                if (status != 200 && status != 204) fail(L.t("Fehler ", "Error ") + status);
                else Net.call = new Net.Call(c.id(), c.name(), "", true, true, System.currentTimeMillis());
            });
        }, mine));
    }

    /** Zugang zum Weiterleitungsserver aus Supabase. Ohne ihn wird nicht angerufen, damit nie eine IP sichtbar ist. */
    private static void relay(int mine, Consumer<String> ready) {
        Net.rpc("call_relay", new JsonObject(), (status, res) -> {
            if (mine != session) return;
            if (status != 200 || !res.isJsonArray() || res.getAsJsonArray().isEmpty())
                fail(L.t("Weiterleitung fehlt (anrufe.sql)", "Relay missing (anrufe.sql)"));
            else ready.accept(res.toString());
        });
    }

    public static void hangUp() {
        if (id != 0) Net.rpc("call_end", body(), (s, r) -> {});
        stop();
    }

    private static void fail(String why) {
        hangUp();
        Net.note = why;
        state = why;
    }

    public static void mute() {
        muted = !muted;
        run("mute(" + muted + ")", r -> {}, session);
    }

    /** Alles beenden: Fenster zu, Mikrofon aus. */
    public static void stop() {
        session++;
        WAITING.clear();
        WebSocket ws = socket;
        Process p = browser;
        socket = null;
        browser = null;
        if (ws != null) ws.abort();
        if (p != null) p.destroy();
        Net.call = null;
        id = 0;
        offer = "";
        answered = camera = false;
        state = "";
        sending.set(false);
        receiving.set(false);
        texture = null;
    }

    public static void tick(Minecraft mc) {
        ticks++;
        if (Net.call != null && Net.call.incoming() && !answered && ticks % 30 == 0 && mc.player != null)
            mc.player.playSound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(), 1f, 1.5f);
        if (Net.linked() && !polling && ticks % 30 == 7) poll();
        if (!connected()) return;
        long now = System.currentTimeMillis();
        if (now - lastSent > 400) grab(mc); // falls der Haken im Renderer nicht greift
        if (camera && Handy.mode != Handy.Mode.CAMERA) {
            camera = false;
            run("off()", r -> {}, session);
        }
        pull();
    }

    private static void poll() {
        polling = true;
        int mine = session;
        Net.rpc("call_poll", new JsonObject(), (status, res) -> {
            polling = false;
            if (mine != session || status != 200 || !res.isJsonObject()) return;
            JsonObject o = res.getAsJsonObject();
            Net.Call c = Net.call;
            if (!o.has("id")) { // nichts offen
                if (c != null && id != 0) stop();
                return;
            }
            boolean incoming = o.get("incoming").getAsBoolean(), active = o.get("status").getAsString().equals("active");
            if (c == null && incoming && !active && !o.get("offer").isJsonNull()) {
                id = o.get("id").getAsLong();
                offer = o.get("offer").getAsString();
                muted = answered = false;
                Net.call = new Net.Call("" + id, o.get("name").getAsString(), "", true, false, System.currentTimeMillis());
                Phone.selected = 0;
            } else if (c != null && !incoming && active && !c.accepted() && !o.get("answer").isJsonNull()) {
                run("accept(" + new Gson().toJson(o.get("answer").getAsString()) + ")", r -> {}, mine);
                Net.call = new Net.Call("" + id, c.name(), "", false, true, System.currentTimeMillis());
            }
        });
    }

    // ---------- Bild senden: genau der Ausschnitt im Rahmen ----------

    /** Wird pro Bild aufgerufen, nimmt aber nur so oft auf wie eingestellt. */
    static void grab(Minecraft mc) {
        if (!connected() || Handy.mode != Handy.Mode.CAMERA || socket == null) return;
        int[] level = LEVELS[quality()];
        long now = System.currentTimeMillis();
        if (now - lastSent < 1000 / level[2] || !sending.compareAndSet(false, true)) return;
        lastSent = now;
        camera = true;
        int w = Handy.tall ? level[1] : level[0], h = Handy.tall ? level[0] : level[1], mine = session;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> WORKER.execute(() -> {
            try (image; NativeImage small = new NativeImage(w, h, false)) {
                int[] f = Photos.frame(image.getWidth(), image.getHeight());
                image.resizeSubRectTo(f[0], f[1], f[2], f[3], small);
                BufferedImage picture = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                int[] line = new int[w];
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) line[x] = small.getPixel(x, y);
                    picture.setRGB(0, y, w, 1, line, 0, w);
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(picture, "jpg", out);
                run("push('" + Base64.getEncoder().encodeToString(out.toByteArray()) + "')", r -> sending.set(false), mine);
            } catch (IOException | RuntimeException e) {
                sending.set(false);
                System.err.println("Taschenhandy Anruf: " + e);
            }
        }));
    }

    // ---------- Bild empfangen ----------

    private static void pull() {
        long now = System.currentTimeMillis();
        if (now - lastPulled < 1000 / LEVELS[quality()][2] || !receiving.compareAndSet(false, true)) return;
        lastPulled = now;
        int mine = session;
        run("pull()", value -> {
            if (!value.isJsonObject()) { receiving.set(false); return; }
            JsonObject o = value.getAsJsonObject();
            String link = o.get("state").getAsString();
            state = link.equals("failed") ? L.t("Keine Verbindung (Netzwerk)", "No connection (network)")
                    : link.equals("connected") ? "" : L.t("Verbinde...", "Connecting...");
            String jpeg = o.get("frame").getAsString();
            if (jpeg.isEmpty()) {
                if (o.get("off").getAsBoolean()) texture = null;
                receiving.set(false);
                return;
            }
            WORKER.execute(() -> decode(Base64.getDecoder().decode(jpeg), mine));
        }, mine);
    }

    private static void decode(byte[] jpeg, int mine) {
        try {
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(jpeg));
            if (picture == null) { receiving.set(false); return; }
            int w = picture.getWidth(), h = picture.getHeight();
            NativeImage image = new NativeImage(w, h, false);
            int[] line = new int[w];
            for (int y = 0; y < h; y++) {
                picture.getRGB(0, y, w, 1, line, 0, w);
                for (int x = 0; x < w; x++) image.setPixel(x, y, line[x] | 0xFF000000);
            }
            Minecraft.getInstance().execute(() -> {
                receiving.set(false);
                if (mine != session) { image.close(); return; }
                if (texture == null || width != w || height != h) {
                    width = w;
                    height = h;
                    texture = new Smooth(() -> "taschenhandy_call", image);
                    Minecraft.getInstance().getTextureManager().register(REMOTE, texture);
                } else {
                    texture.getPixels().copyFrom(image);
                    texture.upload();
                    image.close();
                }
            });
        } catch (IOException | RuntimeException e) {
            receiving.set(false);
        }
    }

    /** Anzeige im Spiel: Mikrofon an, und beim Filmen das Bild des anderen oben rechts. */
    static void hud(GuiGraphicsExtractor g) {
        Net.Call c = Net.call;
        if (c == null || !c.accepted()) return;
        Minecraft mc = Minecraft.getInstance();
        g.fill(6, 6, 12, 12, muted ? 0xFF71717A : 0xFF22C55E);
        g.text(mc.font, c.name() + (muted ? L.t("  stumm", "  muted") : L.t("  Mikrofon an", "  mic on")), 16, 5, 0xFFFFFFFF, true);
        if (Handy.mode != Handy.Mode.CAMERA || texture == null) return;
        int w = width >= height ? g.guiWidth() / 5 : g.guiWidth() / 9, h = w * height / Math.max(1, width);
        int x = g.guiWidth() - w - 6;
        g.fill(x - 2, 4, x + w + 2, 8 + h, 0xFF18181B);
        g.blit(RenderPipelines.GUI_TEXTURED, REMOTE, x, 6, 0, 0, w, h, w, h);
    }

    // ---------- Browserfenster ----------

    private static final String PAGE = """
            <!doctype html><meta charset=utf-8><body><video id=v autoplay muted playsinline></video><audio id=a autoplay></audio>
            <script>
            let pc,mic,rate,sender,last=0;
            const c=document.createElement('canvas'),x=c.getContext('2d'),r=document.createElement('canvas'),y=r.getContext('2d');
            function off(){c.width=16;c.height=16;x.fillRect(0,0,16,16)}
            async function init(bits,ice){rate=bits;off();
             mic=await navigator.mediaDevices.getUserMedia({audio:{echoCancellation:true,noiseSuppression:true,autoGainControl:true}});
             pc=new RTCPeerConnection({iceServers:ice,iceTransportPolicy:'relay'});
             pc.ontrack=e=>{const s=new MediaStream([e.track]);const el=e.track.kind=='video'?v:a;el.srcObject=s;el.play().catch(()=>{})};
             mic.getTracks().forEach(t=>pc.addTrack(t,mic));
             const s=c.captureStream();sender=pc.addTrack(s.getVideoTracks()[0],s);
             setInterval(()=>{if(c.width==16)x.fillRect(0,0,16,16)},500)}
            function tune(){const p=sender.getParameters();if(!p.encodings||!p.encodings.length)return;
             p.encodings[0].maxBitrate=rate;p.degradationPreference='maintain-resolution';sender.setParameters(p).catch(()=>{})}
            function gathered(){return new Promise(done=>{const end=()=>done(pc.localDescription.sdp);
             if(pc.iceGatheringState=='complete')return end();
             pc.onicegatheringstatechange=()=>{if(pc.iceGatheringState=='complete')end()};setTimeout(end,8000)}).then(s=>{if(!s.includes('typ relay'))throw new Error('relay');return s})}
            async function offer(b,ice){await init(b,ice);await pc.setLocalDescription(await pc.createOffer());return gathered()}
            async function answer(b,ice,sdp){await init(b,ice);await pc.setRemoteDescription({type:'offer',sdp});
             await pc.setLocalDescription(await pc.createAnswer());tune();return gathered()}
            async function accept(sdp){await pc.setRemoteDescription({type:'answer',sdp});tune()}
            function push(d){return new Promise(done=>{const i=new Image();i.onload=()=>{if(c.width!=i.width||c.height!=i.height){
             c.width=i.width;c.height=i.height}x.drawImage(i,0,0);done(true)};i.onerror=()=>done(false);i.src='data:image/jpeg;base64,'+d})}
            function mute(m){mic&&mic.getAudioTracks().forEach(t=>t.enabled=!m)}
            function pull(){const out={state:pc?pc.connectionState:'new',frame:'',off:v.videoWidth<=16};
             if(v.videoWidth>16&&v.currentTime!=last){last=v.currentTime;r.width=v.videoWidth;r.height=v.videoHeight;
             y.drawImage(v,0,0);out.frame=r.toDataURL('image/jpeg',0.85).split(',')[1]}return out}
            </script>""";

    private static int launch() {
        int mine = ++session;
        state = L.t("Verbinde...", "Connecting...");
        if (!hooked) {
            hooked = true;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> { Process p = browser; if (p != null) p.destroy(); }));
        }
        return mine;
    }

    /** JavaScript im Anruffenster ausfuehren; startet das Fenster beim ersten Aufruf. */
    private static void run(String script, Consumer<JsonElement> done, int mine) {
        if (mine != session) return;
        WebSocket ws = socket;
        if (ws == null) {
            if (script.startsWith("offer(") || script.startsWith("answer(")) open(script, done, mine);
            return;
        }
        synchronized (WAITING) {
            int n = ++ids;
            WAITING.put(n, done);
            JsonObject params = new JsonObject();
            params.addProperty("expression", script);
            params.addProperty("returnByValue", true);
            params.addProperty("awaitPromise", true);
            JsonObject message = new JsonObject();
            message.addProperty("id", n);
            message.addProperty("method", "Runtime.evaluate");
            message.add("params", params);
            String text = message.toString();
            chain = chain.handle((a, b) -> null).thenCompose(a -> ws.sendText(text, true));
        }
    }

    private static void open(String first, Consumer<JsonElement> done, int mine) {
        Path exe = TikTok.findBrowser();
        if (exe == null) {
            fail(L.t("Edge/Chrome fehlt", "Edge/Chrome missing"));
            return;
        }
        Path profile = config("taschenhandy-anruf");
        daemon(() -> {
            try {
                Files.createDirectories(profile);
                Path page = profile.resolve("call.html"), port = profile.resolve("DevToolsActivePort");
                Files.writeString(page, PAGE, StandardCharsets.UTF_8);
                Files.deleteIfExists(port);
                Process p = new ProcessBuilder(exe.toString(), "--remote-debugging-port=0", "--user-data-dir=" + profile,
                        "--no-first-run", "--no-default-browser-check", "--window-position=-32000,-32000",
                        "--window-size=320,240", "--use-fake-ui-for-media-stream", "--autoplay-policy=no-user-gesture-required",
                        "--disable-backgrounding-occluded-windows", "--disable-renderer-backgrounding",
                        "--disable-background-timer-throttling", "--disable-features=CalculateNativeWinOcclusion",
                        "--app=" + page.toUri())
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
                if (mine != session) { p.destroy(); return; }
                browser = p;
                String target = null;
                for (int i = 0; i < 60 && target == null && mine == session; i++) {
                    Thread.sleep(250);
                    if (!Files.exists(port)) continue;
                    List<String> lines = Files.readAllLines(port);
                    if (lines.isEmpty()) continue;
                    HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + lines.get(0).trim() + "/json/list")).build();
                    for (JsonElement e : JsonParser.parseString(HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body()).getAsJsonArray()) {
                        JsonObject o = e.getAsJsonObject();
                        if (o.get("url").getAsString().endsWith("call.html")) target = o.get("webSocketDebuggerUrl").getAsString();
                    }
                }
                if (target == null) throw new IllegalStateException("keine Verbindung zum Browser");
                WebSocket ws = HTTP.newWebSocketBuilder().buildAsync(URI.create(target), new Reader(mine)).join();
                Thread.sleep(500); // Seite fertig laden
                Minecraft.getInstance().execute(() -> {
                    if (mine != session) { ws.abort(); return; }
                    socket = ws;
                    run(first, done, mine);
                });
            } catch (Exception e) {
                System.err.println("Taschenhandy Anruf: " + e);
                Minecraft.getInstance().execute(() -> {
                    if (mine == session) fail(L.t("Anruf startet nicht", "Call failed to start"));
                });
            }
        }).start();
    }

    private static final class Reader implements WebSocket.Listener {
        private final StringBuilder text = new StringBuilder();
        private final int mine;

        Reader(int mine) { this.mine = mine; }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                JsonObject o = JsonParser.parseString(text.toString()).getAsJsonObject();
                text.setLength(0);
                Consumer<JsonElement> done = o.has("id") ? WAITING.remove(o.get("id").getAsInt()) : null;
                if (done != null) Minecraft.getInstance().execute(() -> {
                    if (mine != session || !o.has("result")) return;
                    JsonObject result = o.getAsJsonObject("result");
                    if (result.has("exceptionDetails")) {
                        System.err.println("Taschenhandy Anruf: " + result);
                        fail(result.toString().contains("relay") ? L.t("Weiterleitung geht nicht", "Relay not working")
                                : L.t("Mikrofon oder Anruf fehlgeschlagen", "Microphone or call failed"));
                        return;
                    }
                    JsonElement value = result.getAsJsonObject("result").get("value");
                    done.accept(value == null ? new JsonObject() : value);
                });
            }
            ws.request(1);
            return null;
        }
    }
}
