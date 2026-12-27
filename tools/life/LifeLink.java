/*
 * Build-time linker for one explicitly supplied Android UI module. No runtime loader,
 * no package-manager API, no application/network code here. The inputs are pinned by
 * build.py; every component must be declared in the host's source manifest.
 */
import com.android.aapt.Resources;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.rewriter.MethodRewriter;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.android.tools.smali.dexlib2.rewriter.TypeRewriter;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipFile;
import static java.util.Objects.requireNonNull;

public final class LifeLink {
    static void check(boolean ok, String why) {
        if (!ok) throw new IllegalArgumentException(why);
    }

    static byte[] part(ZipFile zip, String path) throws IOException {
        try (var stream = zip.getInputStream(requireNonNull(zip.getEntry(path), path))) {
            return stream.readAllBytes();
        }
    }

    // Both R8 products already have their own private class names. Only the small set
    // of overlapping *library* symbols can be relocated. Android platform shims and
    // the byte-identical graphics JNI library are shared with the host.
    static boolean shared(String type) {
        return type.startsWith("Landroidx/graphics/path/") ||
            (type.startsWith("Landroid/") && !type.startsWith("Landroid/support/"));
    }

    static boolean library(String t) {
        return t.startsWith("Landroidx/") || t.startsWith("Landroid/support/") ||
            t.startsWith("Lcom/google/android/gms/") ||
            t.equals("Lokhttp3/internal/publicsuffix/PublicSuffixDatabase;");
    }

    static Set<String> types(DexBackedDexFile dex) {
        var result = new HashSet<String>();
        for (ClassDef def : dex.getClasses()) check(result.add(def.getType()), "duplicate input type");
        return result;
    }

    static DexBackedDexFile dex(byte[] bytes) {
        return new DexBackedDexFile(null, bytes);
    }

    // The private module has one lazy-list item keyed "about-section", and exactly
    // one factory for its three-tab state. Adapt just these two UI boundaries in
    // the pinned build. No change to services, credentials or device operations.
    static final String ACCOUNT = "Lla/s2;";
    static final String TABS = "Luf/k0;";
    static final String FACTORY = "Lcom/schedule/rachelding/ui/life/LifeComponentFactory;";

    static boolean isKey(Instruction instruction, String key) {
        return instruction instanceof ReferenceInstruction ref
            && ref.getReference() instanceof StringReference label && label.getString().equals(key);
    }

    static Method withBody(Method m, MutableMethodImplementation body) {
        return new ImmutableMethod(m.getDefiningClass(),m.getName(),m.getParameters(),m.getReturnType(),
            m.getAccessFlags(),m.getAnnotations(),m.getHiddenApiRestrictions(),body);
    }

    static Method campusMenu(Method m) {
        if (m.getDefiningClass().equals(ACCOUNT) && m.getName().equals("invoke")) {
            var model = new MutableMethodImplementation(requireNonNull(m.getImplementation()));
            var instructions = model.getInstructions();
            int item = -1;
            for (int i=0; i<instructions.size(); i++) {
                if (!isKey(instructions.get(i), "about-section")) continue;
                check(item < 0, "ambiguous About item");
                item = i;
            }
            check(item >= 0 && item+2 < instructions.size(), "missing About item");
            check(instructions.get(item+1) instanceof ReferenceInstruction val
                && val.getReference() instanceof FieldReference row
                && row.getDefiningClass().equals("Lla/j1;") && row.getName().equals("P")
                && instructions.get(item+2) instanceof ReferenceInstruction registration
                && registration.getReference() instanceof MethodReference add
                && add.getDefiningClass().equals("Ld1/t;") && add.getName().equals("a")
                && add.getReturnType().equals("V"), "unexpected About menu layout");
            // Remove the entire item registration. No blank header, dead link,
            // invisible touch target or trailing space in either account state.
            for (int i=2; i>=0; --i) model.removeInstruction(item+i);
            // The host renders Appearance once. Match the pinned LazyList item
            // by its key and method signature, never by an absolute index.
            instructions = model.getInstructions();
            int appearance = -1;
            for (int i=0; i<instructions.size(); i++) {
                if (!isKey(instructions.get(i), "appearance-section")) continue;
                check(appearance < 0, "ambiguous appearance item");
                appearance = i;
            }
            check(appearance >= 0 && appearance+1 < instructions.size()
                && instructions.get(appearance+1) instanceof ReferenceInstruction registration
                && registration.getReference() instanceof MethodReference add
                && add.getDefiningClass().equals("Ld1/t;") && add.getName().equals("a")
                && add.getParameterTypes().equals(java.util.List.of(
                    "Ljava/lang/String;", "Ljava/lang/Object;", "Lb2/i;"))
                && add.getReturnType().equals("V"), "unexpected appearance menu layout");
            model.removeInstruction(appearance+1);
            model.removeInstruction(appearance);
            return withBody(m,model);
        }
        if (m.getDefiningClass().equals(TABS) && m.getName().equals("a")) {
            var model = new MutableMethodImplementation(requireNonNull(m.getImplementation()));
            var sequence = model.getInstructions();
            check(sequence.size()==4 && sequence.get(1).getOpcode()==Opcode.IGET
                && sequence.get(1) instanceof TwoRegisterInstruction index && index.getRegisterA()==1
                && sequence.get(1) instanceof ReferenceInstruction field
                && field.getReference() instanceof FieldReference start
                && start.getDefiningClass().equals(TABS) && start.getType().equals("I")
                && sequence.get(2) instanceof ReferenceInstruction create
                && create.getReference() instanceof MethodReference ctor
                && ctor.getDefiningClass().equals("Luf/n0;") && ctor.getName().equals("<init>")
                && ctor.getParameterTypes().equals(java.util.List.of("I")),
                "unsupported initial tab model");
            // Only the initial page comes from the private Activity's action. After
            // creation all selections and saved UI state stay native to the module.
            model.replaceInstruction(1, new BuilderInstruction21c(Opcode.SGET,1,
                new ImmutableFieldReference(FACTORY,"initialPage","I")));
            return withBody(m,model);
        }
        return m;
    }

    static void verifyMenu(DexBackedDexFile host, DexBackedDexFile module) {
        int aboutKeys=0, appearanceKeys=0, accountMenus=0, tabFactories=0, linkedTabs=0, landingFields=0;
        for (var c : host.getClasses()) if (c.getType().equals(FACTORY)) {
            for (var f : c.getStaticFields()) if (f.getName().equals("initialPage")
                && f.getType().equals("I") && (f.getAccessFlags() & 1) != 0) landingFields++;
        }
        for (var c : module.getClasses()) {
            for (var m : c.getMethods()) {
                if (m.getImplementation()==null) continue;
                if (c.getType().equals(ACCOUNT) && m.getName().equals("invoke")) accountMenus++;
                for (var op : m.getImplementation().getInstructions()) {
                    if (isKey(op,"about-section")) aboutKeys++;
                    if (isKey(op,"appearance-section")) appearanceKeys++;
                    if (!(op instanceof ReferenceInstruction ref)) continue;
                    if (ref.getReference() instanceof MethodReference f &&
                        f.getDefiningClass().equals(TABS) && f.getName().equals("<init>")) tabFactories++;
                    if (ref.getReference() instanceof FieldReference f &&
                        f.getDefiningClass().equals(FACTORY) && f.getName().equals("initialPage")) linkedTabs++;
                }
            }
        }
        check(landingFields==1 && linkedTabs==1 && accountMenus==1 && aboutKeys==0 && appearanceKeys==0 && tabFactories==1,
            "UI binding failed: field="+landingFields+" route="+linkedTabs+" account="+accountMenus+
            " appearance="+appearanceKeys+" about="+aboutKeys+" tabs="+tabFactories);
        System.out.println("Profile UI: one initial route, no about-section or appearance-section in the Life list.");
    }

    static void linkClasses(ZipFile app, ZipFile life, Path target) throws IOException {
        final var primary = types(dex(part(app, "classes.dex")));
        final var module = dex(part(life, "classes.dex"));
        check(app.getEntry("classes2.dex")==null && life.getEntry("classes2.dex")==null, "unreviewed multidex input");
        final var rename = new TreeMap<String, String>();
        var omitted = new HashSet<String>();
        var all = types(module);
        for (String type : all) {
            if (!primary.contains(type)) continue;
            if (shared(type)) {
                omitted.add(type);
                continue;
            }
            check(library(type), "unreviewed class conflict: " + type);
            String scoped = "Llifelibs/" + type.substring(1);
            check(!primary.contains(scoped) && !all.contains(scoped), "occupied prefix");
            rename.put(type, scoped);
        }
        for (String required : new String[]{"androidx/startup/InitializationProvider",
                "androidx/emoji2/text/EmojiCompatInitializer","androidx/lifecycle/ProcessLifecycleInitializer",
                "com/google/android/gms/common/api/GoogleApiActivity"}) {
            check(rename.containsKey("L" + required + ";"), "manifest/linker mismatch: " + required);
        }
        var relocation = new DexRewriter(new RewriterModule() {
            public Rewriter<Method> getMethodRewriter(Rewriters r) {
                return new MethodRewriter(r) {
                    @Override public Method rewrite(Method m) {
                        return super.rewrite(campusMenu(m));
                    }
                };
            }

            public Rewriter<String> getTypeRewriter(Rewriters r) {
                return new TypeRewriter() {
                    @Override protected String rewriteUnwrappedType(String type) {
                        return rename.getOrDefault(type, type);
                    }
                };
            }
        });
        var keep = new ArrayList<ClassDef>();
        for (ClassDef def : module.getClasses()) {
            if (!omitted.contains(def.getType())) keep.add(relocation.getClassDefRewriter().rewrite(def));
        }
        var result = new ImmutableDexFile(module.getOpcodes(), keep);
        DexPool.writeTo(target.toString(), result);
        var finalDex = dex(Files.readAllBytes(target));
        verifyMenu(dex(part(app,"classes.dex")),finalDex);
        var linked = types(finalDex);
        check(linked.size() + omitted.size() == all.size(), "lost class");
        for (var name : linked) check(!primary.contains(name), "remaining duplicate");
        for (var name : all) {
            if (!omitted.contains(name)) check(linked.contains(rename.getOrDefault(name,name)), name);
        }
        System.out.printf("Static types: host=%d, life=%d, shared=%d, scoped libraries=%d, overlap=0%n",
            primary.size(),linked.size(),omitted.size(),rename.size());
    }

    static Resources.ResourceTable table(ZipFile zip, int id) throws IOException {
        var t = Resources.ResourceTable.parseFrom(part(zip,"resources.pb"));
        check(t.getPackageCount()==1 && t.getPackage(0).getPackageId().getId()==id, "expected resource package "+id);
        return t;
    }

    /**
     * The host has to use package 0x80 next to the precompiled 0x7f feature. Keep
     * launcher icon IDs positive for external icon caches that treat signed IDs
     * as invalid. Alias only the star file table, not the assets or the host's R.
     * Existing feature entries are never replaced. Map only the original PNGs.
     */
    static void desktopIcons(ZipFile host, Resources.Package shell, Resources.Package.Builder feature,
                             Path dest) throws IOException {
        var from = shell.getTypeList().stream().filter(t -> "mipmap".equals(t.getName()))
            .findFirst().orElseThrow();
        var to = feature.getTypeBuilderList().stream().filter(t -> "mipmap".equals(t.getName()))
            .findFirst().orElseThrow();
        int next = 1 + to.getEntryList().stream().mapToInt(e -> e.getEntryId().getId()).max().orElse(-1);
        var ids = new TreeMap<Integer,Integer>();
        for (var icon : from.getEntryList()) {
            if (!"ic_launcher_star".equals(icon.getName())) continue;
            String key = icon.getName();
            check(next <= 0xffff && to.getEntryList().stream().noneMatch(e -> e.getName().equals(key)),
                "launcher table conflict");
            check(icon.getConfigValueCount()==5, "five original launcher PNG densities required");
            for (var config : icon.getConfigValueList()) {
                var item = config.getValue().getItem();
                check(item.hasFile() && item.getFile().getPath().endsWith(".png"),
                      "launcher must use original SchedR PNGs, never an XML override");
            }
            var copy = icon.toBuilder();
            copy.getEntryIdBuilder().setId(next);
            to.addEntry(copy);
            int source = (shell.getPackageId().getId()<<24) | (from.getTypeId().getId()<<16) | icon.getEntryId().getId();
            int target = (feature.getPackageId().getId()<<24) | (to.getTypeId().getId()<<16) | next++;
            check(source < 0 && target > 0 && ids.put(source, target)==null, "launcher mapping");
        }
        check(ids.size()==1, "fixed star icon required");
        var manifest = Resources.XmlNode.parseFrom(part(host, "AndroidManifest.xml")).toBuilder();
        var app = manifest.getElementBuilder().getChildBuilderList().stream()
            .filter(n -> n.hasElement() && "application".equals(n.getElement().getName()))
            .findFirst().orElseThrow().getElementBuilder();
        var nodes = new ArrayList<Resources.XmlElement.Builder>();
        nodes.add(app);
        for (var node : app.getChildBuilderList()) {
            if (!node.hasElement()) continue;
            var el = node.getElementBuilder();
            if (!"activity".equals(el.getName()) && !"activity-alias".equals(el.getName())) continue;
            if (el.getAttributeList().stream().anyMatch(a -> "name".equals(a.getName()) &&
                ("com.schedule.rachelding.LauncherStar".equals(a.getValue()) ||
                 "com.schedule.rachelding.LauncherDefault".equals(a.getValue())))) nodes.add(el);
        }
        check(nodes.size()==3, "launcher components");
        for (var el : nodes) {
            int rewritten = 0;
            for (var attr : el.getAttributeBuilderList()) {
                if (!"http://schemas.android.com/apk/res/android".equals(attr.getNamespaceUri())) continue;
                if (!"icon".equals(attr.getName()) && !"roundIcon".equals(attr.getName())) continue;
                var ref = attr.getCompiledItemBuilder().getRefBuilder();
                check(ids.containsKey(ref.getId()), "unexpected icon resource");
                ref.setId(ids.get(ref.getId()));
                ++rewritten;
            }
            check(rewritten==2, "normal and round icon required");
        }
        Files.write(dest.resolve("AndroidManifest.xml"), manifest.build().toByteArray());
    }

    static void linkResources(ZipFile app, ZipFile feature, Path dest) throws IOException {
        var main = table(app,128).toBuilder();
        var imported = table(feature,127);
        var pkg = imported.getPackage(0).toBuilder();
        check(pkg.getPackageName().equals("com.qiekj.lite"),"unexpected life namespace");
        int references=0;
        for (var type : pkg.getTypeBuilderList()) for (var entry : type.getEntryBuilderList()) {
            for (var conf : entry.getConfigValueBuilderList()) {
                var v = conf.getValueBuilder();
                if (!v.hasItem() || !v.getItem().hasFile()) continue;
                var file = v.getItemBuilder().getFileBuilder();
                String path=file.getPath();
                check(path.startsWith("res/") && !path.contains("..") && feature.getEntry(path)!=null,path);
                file.setPath("res/life_"+path.substring(4));
                ++references;
            }
        }
        check(references>0, "missing resources");
        desktopIcons(app, main.getPackage(0), pkg, dest);
        main.addPackage(pkg);
        Files.write(dest.resolve("resources.pb"),main.build().toByteArray());
        System.out.printf("Resource namespaces: host=0x80 life=0x7f, %d references.%n",references);
    }

    public static void main(String[] args) throws Exception {
        check(args.length==5, "Expected host, life, host resources, life resources, stage");
        try (ZipFile host = new ZipFile(args[0]); ZipFile life = new ZipFile(args[1]);
             ZipFile hr = new ZipFile(args[2]); ZipFile lr = new ZipFile(args[3])) {
            Path dir=Path.of(args[4]);
            linkClasses(host, life, dir.resolve("classes2.dex"));
            linkResources(hr,lr,dir);
        }
    }
}
