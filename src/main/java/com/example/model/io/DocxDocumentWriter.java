package com.example.model.io;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.w3c.dom.Element;

import com.example.model.i18n.AppLanguage;
import com.example.model.i18n.I18n;
import com.example.view.FontCatalog;

public final class DocxDocumentWriter {

    private static final String REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private static final String ROOT_RELS = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
            <Relationship Id="rId1" Type="%s/officeDocument" Target="word/document.xml"/>\
            </Relationships>""".formatted(REL_NS);

    private static final String ITEM_RELS = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
            <Relationship Id="rId1" Type="%s/customXmlProps" Target="itemProps1.xml"/>\
            </Relationships>""".formatted(REL_NS);

    private static final String ITEM_PROPS = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <ds:datastoreItem ds:itemID="{6B1F5C3E-2D4A-4E8B-9C7A-1F0E3A5B7D91}" \
            xmlns:ds="http://schemas.openxmlformats.org/officeDocument/2006/customXml">\
            <ds:schemaRefs><ds:schemaRef ds:uri="urn:typo:docx-sidecar:1"/></ds:schemaRefs>\
            </ds:datastoreItem>""";

    private static final String STYLES = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">\
            <w:docDefaults><w:rPrDefault><w:rPr>\
            <w:rFonts w:ascii="%1$s" w:hAnsi="%1$s" w:eastAsia="%1$s" w:cs="%1$s"/>\
            <w:sz w:val="24"/><w:szCs w:val="24"/><w:lang w:val="%2$s"/>\
            </w:rPr></w:rPrDefault>\
            <w:pPrDefault><w:pPr><w:spacing w:after="0" w:line="240" w:lineRule="auto"/></w:pPr></w:pPrDefault>\
            </w:docDefaults>\
            <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>\
            <w:style w:type="character" w:default="1" w:styleId="DefaultParagraphFont">\
            <w:name w:val="Default Paragraph Font"/><w:uiPriority w:val="1"/><w:semiHidden/></w:style>\
            <w:style w:type="character" w:styleId="Hyperlink"><w:name w:val="Hyperlink"/>\
            <w:basedOn w:val="DefaultParagraphFont"/><w:uiPriority w:val="99"/>\
            <w:rPr><w:color w:val="0563C1"/><w:u w:val="single"/></w:rPr></w:style>\
            <w:style w:type="paragraph" w:styleId="Footer"><w:name w:val="footer"/><w:basedOn w:val="Normal"/>\
            <w:pPr><w:jc w:val="center"/></w:pPr><w:rPr><w:sz w:val="20"/><w:szCs w:val="20"/></w:rPr></w:style>\
            <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/>\
            <w:next w:val="Normal"/><w:uiPriority w:val="9"/><w:qFormat/><w:pPr><w:keepNext/>\
            <w:spacing w:before="240" w:after="120"/><w:outlineLvl w:val="0"/></w:pPr>\
            <w:rPr><w:b/><w:sz w:val="48"/><w:szCs w:val="48"/></w:rPr></w:style>\
            <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/>\
            <w:next w:val="Normal"/><w:uiPriority w:val="9"/><w:qFormat/><w:pPr><w:keepNext/>\
            <w:spacing w:before="200" w:after="80"/><w:outlineLvl w:val="1"/></w:pPr>\
            <w:rPr><w:b/><w:sz w:val="36"/><w:szCs w:val="36"/></w:rPr></w:style>\
            <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:basedOn w:val="Normal"/>\
            <w:next w:val="Normal"/><w:uiPriority w:val="9"/><w:qFormat/><w:pPr><w:keepNext/>\
            <w:spacing w:before="160" w:after="80"/><w:outlineLvl w:val="2"/></w:pPr>\
            <w:rPr><w:b/><w:sz w:val="28"/><w:szCs w:val="28"/></w:rPr></w:style>\
            <w:style w:type="paragraph" w:styleId="TOC1"><w:name w:val="toc 1"/><w:basedOn w:val="Normal"/>\
            <w:next w:val="Normal"/><w:uiPriority w:val="39"/><w:pPr><w:spacing w:after="60"/>\
            <w:ind w:left="0"/></w:pPr></w:style>\
            <w:style w:type="paragraph" w:styleId="TOC2"><w:name w:val="toc 2"/><w:basedOn w:val="Normal"/>\
            <w:next w:val="Normal"/><w:uiPriority w:val="39"/><w:pPr><w:spacing w:after="60"/>\
            <w:ind w:left="360"/></w:pPr></w:style>\
            <w:style w:type="paragraph" w:styleId="TOC3"><w:name w:val="toc 3"/><w:basedOn w:val="Normal"/>\
            <w:next w:val="Normal"/><w:uiPriority w:val="39"/><w:pPr><w:spacing w:after="60"/>\
            <w:ind w:left="720"/></w:pPr></w:style>\
            <w:style w:type="paragraph" w:customStyle="1" w:styleId="TypOCode"><w:name w:val="TypO Code"/>\
            <w:basedOn w:val="Normal"/><w:pPr><w:shd w:val="clear" w:color="auto" w:fill="F2F2F2"/></w:pPr>\
            <w:rPr><w:rFonts w:ascii="Consolas" w:hAnsi="Consolas" w:cs="Consolas"/></w:rPr></w:style>\
            </w:styles>""";

    public void write(List<PageContent> pages, Path target) throws IOException {
        WordXmlWriter w = new WordXmlWriter();
        String document = w.documentXml(pages); 

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            put(zip, "[Content_Types].xml", contentTypes(w));
            put(zip, "_rels/.rels", ROOT_RELS);
            put(zip, "word/document.xml", document);
            put(zip, "word/_rels/document.xml.rels", documentRels(w));
            put(zip, "word/styles.xml", STYLES.formatted(Ooxml.esc(FontCatalog.defaultFamily()),
                    I18n.active() == AppLanguage.FR ? "fr-FR" : "en-US"));
            put(zip, "word/numbering.xml", w.numberingXml());
            for (Map.Entry<String, String> part : w.marginParts().entrySet()) {
                put(zip, "word/" + part.getKey() + ".xml", part.getValue());
                put(zip, "word/_rels/" + part.getKey() + ".xml.rels", relationships(w.marginRelationships(part.getKey())));
            }
            for (Map.Entry<String, byte[]> m : w.media().entrySet())
                put(zip, m.getKey(), m.getValue());
            put(zip, "customXml/item1.xml", w.sidecar().toXml());
            put(zip, "customXml/_rels/item1.xml.rels", ITEM_RELS);
            put(zip, "customXml/itemProps1.xml", ITEM_PROPS);
        }
        SafeFiles.write(target, file -> Files.write(file, bytes.toByteArray()));
    }

    private static String contentTypes(WordXmlWriter w) {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">");
        sb.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>");
        sb.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>");
        for (String ext : w.mediaExtensions()) {
            String type = switch (ext) {
                case "jpg" -> "image/jpeg";
                case "gif" -> "image/gif";
                case "bmp" -> "image/bmp";
                default -> "image/png";
            };
            sb.append("<Default Extension=\"").append(ext).append("\" ContentType=\"").append(type).append("\"/>");
        }
        sb.append("<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>");
        sb.append("<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>");
        sb.append("<Override PartName=\"/word/numbering.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml\"/>");
        for (String part : w.marginParts().keySet())
            sb.append("<Override PartName=\"/word/").append(part)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.")
                    .append(part.startsWith("header") ? "header" : "footer").append("+xml\"/>");
        sb.append("<Override PartName=\"/customXml/itemProps1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.customXmlProperties+xml\"/>");
        return sb.append("</Types>").toString();
    }

    private static String documentRels(WordXmlWriter w) {
        StringBuilder margins = new StringBuilder();
        for (String part : w.marginParts().keySet())
            margins.append("<Relationship Id=\"").append(WordXmlWriter.marginRel(part)).append("\" Type=\"").append(REL_NS)
                    .append(part.startsWith("header") ? "/header" : "/footer").append("\" Target=\"").append(part)
                    .append(".xml\"/>");
        return relationships("<Relationship Id=\"rId1\" Type=\"" + REL_NS + "/styles\" Target=\"styles.xml\"/>"
                + "<Relationship Id=\"rId3\" Type=\"" + REL_NS + "/customXml\" Target=\"../customXml/item1.xml\"/>"
                + "<Relationship Id=\"rId4\" Type=\"" + REL_NS + "/numbering\" Target=\"numbering.xml\"/>" + margins
                + w.relationshipsXml());
    }

    private static String relationships(String all) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" + all
                + "</Relationships>";
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        put(zip, name, content.getBytes(StandardCharsets.UTF_8));
    }

    private static void put(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }

    private List<String> losses = List.of();

    public List<String> losses() {
        return losses;
    }

    public List<PageContent> read(Path source) throws IOException {
        Map<String, byte[]> parts = new HashMap<>();
        try (ZipFile zip = new ZipFile(source.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (e.isDirectory())
                    continue;
                try (InputStream in = zip.getInputStream(e)) {
                    parts.put(e.getName(), in.readAllBytes());
                }
            }
        } catch (ZipException e) {
            throw new IOException(I18n.t("file.error.word", e.getMessage()), e);
        }
        try {
            String docPath = mainPart(parts);
            List<PageContent> pages = new WordXmlReader(parts, docPath).read();
            losses = WordLosses.of(parts, docPath, DocxSidecar.isIn(parts));
            return pages;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(I18n.t("file.error.word", e.getMessage()), e);
        }
    }

    private static String mainPart(Map<String, byte[]> parts) {
        byte[] rels = parts.get("_rels/.rels");
        if (rels != null) {
            try {
                var nl = Ooxml.parse(rels).getDocumentElement().getElementsByTagNameNS("*", "Relationship");
                for (int i = 0; i < nl.getLength(); i++) {
                    Element r = (Element) nl.item(i);
                    if (r.getAttribute("Type").endsWith("/officeDocument")) {
                        String t = r.getAttribute("Target");
                        return t.startsWith("/") ? t.substring(1) : t;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return "word/document.xml";
    }
}