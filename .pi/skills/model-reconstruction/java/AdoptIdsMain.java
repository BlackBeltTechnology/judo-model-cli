package recon;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.xmi.XMLResource;

/**
 * {@code adopt-ids <reference> <rebuilt> <out.model>}: writes the rebuilt model with the reference's xmi:ids on every
 * element at the same canonical path (fresh ids stay on the rest). A model rebuilt from scratch can then replace the
 * original where ids are consumed (generated UI ids, e2e selectors, liquibase remarks). Prints how many were adopted.
 */
public final class AdoptIdsMain {
    private AdoptIdsMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.out.println("usage: adopt-ids <reference.model> <rebuilt.model> <out.model>");
            System.exit(2);
        }
        XMLResource ref = (XMLResource) Load.load(Path.of(args[0]));
        XMLResource cur = (XMLResource) Load.load(Path.of(args[1]));
        Map<String, EObject> refByPath = new HashMap<>();
        Canonical.paths(ref).forEach((o, p) -> refByPath.put(p, o));
        Map<EObject, String> curPaths = Canonical.paths(cur);
        // old id -> reference id, for every element at a reference path
        Map<String, String> rename = new HashMap<>();
        for (Map.Entry<EObject, String> e : curPaths.entrySet()) {
            EObject r = refByPath.get(e.getValue());
            String oldId = cur.getID(e.getKey()), newId = r == null ? null : ref.getID(r);
            if (oldId != null && newId != null) rename.put(oldId, newId);
        }
        // keep the CLI's serialization byte for byte: swap id tokens in the text (ids and every reference to them);
        // a re-save with plain EMF options drops default values that older ESM readers need
        String text = Files.readString(Path.of(args[1]), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("[_A-Za-z0-9-]{16,}").matcher(text);
        StringBuilder out = new StringBuilder(text.length());
        int adopted = 0;
        while (m.find()) {
            String id = rename.get(m.group());
            if (id != null) adopted++;
            m.appendReplacement(out, Matcher.quoteReplacement(id != null ? id : m.group()));
        }
        m.appendTail(out);
        Files.writeString(Path.of(args[2]), out.toString(), StandardCharsets.UTF_8);
        System.out.println("adopted " + rename.size() + " ids (" + adopted + " occurrences) -> " + args[2]);
    }
}
