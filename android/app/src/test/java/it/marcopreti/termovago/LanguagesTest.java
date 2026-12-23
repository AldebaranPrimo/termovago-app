// Tests of the translations: every language has all the phrases of the base one, none extra, and with the same placeholders. A
// "%1$s" forgotten in one language would make a value disappear, or crash the app only for those who use it in that language.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

public class LanguagesTest {

    private static final File RESOURCES = new File("src/main/res");
    private static final Pattern PLACEHOLDER = Pattern.compile("%(\\d+\\$)?[,.\\d]*[a-z]|%%");

    // The phrases of a language, by name; plurals as "name/other". Without what is not translated.
    private static Map<String, String> phrases(String folder) throws Exception {
        Map<String, String> phrases = new TreeMap<>();
        NodeList children = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File(RESOURCES, folder + "/strings.xml")).getDocumentElement().getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (!(children.item(i) instanceof Element)) {
                continue;
            }
            Element e = (Element) children.item(i);
            String name = e.getAttribute("name");
            if (e.getAttribute("translatable").equals("false")) {
                continue;
            }
            NodeList forms = e.getElementsByTagName("item");
            for (int k = 0; k < forms.getLength(); k++) {
                phrases.put(name + "/" + ((Element) forms.item(k)).getAttribute("quantity"), text(forms.item(k)));
            }
            if (forms.getLength() == 0) {
                assertFalse("repeated: " + name, phrases.containsKey(name));
                phrases.put(name, text(e));
            }
        }
        return phrases;
    }

    private static String text(Node n) {
        return n.getTextContent().replace("\\n", "\n").replace("\\'", "'");
    }

    // The phrases of a language as Android would give them on a phone from that country.
    static Weather.Texts texts(String folder, Locale country) throws Exception {
        Map<String, String> phrases = phrases(folder);
        Map<Integer, String> names = new TreeMap<>();
        for (Field field : R.string.class.getFields()) {
            names.put(field.getInt(null), field.getName());
        }
        return (phrase, values) -> String.format(country, phrases.get(names.get(phrase)), values);
    }

    private static TreeSet<String> placeholders(String phrase) {
        TreeSet<String> found = new TreeSet<>();
        Matcher m = PLACEHOLDER.matcher(phrase);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    @Test
    public void everyLanguageIsComplete() throws Exception {
        Map<String, String> base = phrases("values");
        assertEquals("en", base.get("language"));
        assertTrue(base.size() > 150);
        File[] others = RESOURCES.listFiles((d, name) -> name.startsWith("values-") && new File(d, name + "/strings.xml").exists());
        assertTrue("at least Italian", others.length >= 1);
        for (File folder : others) {
            Map<String, String> phrases = phrases(folder.getName());
            assertEquals(folder.getName(), base.keySet(), phrases.keySet());
            assertEquals("values-" + phrases.get("language"), folder.getName());
            for (String name : base.keySet()) {
                assertEquals(folder.getName() + ", " + name, placeholders(base.get(name)), placeholders(phrases.get(name)));
                assertFalse(folder.getName() + ", " + name + " is empty", phrases.get(name).isBlank());
            }
        }
    }
}
