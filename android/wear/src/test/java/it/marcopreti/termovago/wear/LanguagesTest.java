// Tests of the translations of the watch app, as in the phone app: every language has all the phrases of the base one, none extra,
// with the same placeholders and none empty.
package it.marcopreti.termovago.wear;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

public class LanguagesTest {

    private static final File RESOURCES = new File("src/main/res");
    private static final Pattern PLACEHOLDER = Pattern.compile("%(\\d+\\$)?[,.\\d]*[a-z]|%%");

    private static Map<String, String> phrases(String folder) throws Exception {
        Map<String, String> phrases = new TreeMap<>();
        NodeList strings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File(RESOURCES, folder + "/strings.xml")).getDocumentElement().getElementsByTagName("string");
        for (int i = 0; i < strings.getLength(); i++) {
            Element e = (Element) strings.item(i);
            if (!e.getAttribute("translatable").equals("false")) {
                assertFalse("repeated: " + e.getAttribute("name"), phrases.containsKey(e.getAttribute("name")));
                phrases.put(e.getAttribute("name"), e.getTextContent());
            }
        }
        return phrases;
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
        assertFalse(base.isEmpty());
        File[] others = RESOURCES.listFiles((d, name) -> name.startsWith("values-") && new File(d, name + "/strings.xml").exists());
        assertTrue("at least Italian", others.length >= 1);
        for (File folder : others) {
            Map<String, String> phrases = phrases(folder.getName());
            assertEquals(folder.getName(), base.keySet(), phrases.keySet());
            for (String name : base.keySet()) {
                assertEquals(folder.getName() + ", " + name, placeholders(base.get(name)), placeholders(phrases.get(name)));
                assertFalse(folder.getName() + ", " + name + " is empty", phrases.get(name).isBlank());
            }
        }
    }
}
