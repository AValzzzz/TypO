package com.example.model.io;

import java.awt.print.Book;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import javax.print.PrintService;
import javax.print.PrintServiceLookup;
import javax.print.attribute.HashPrintRequestAttributeSet;
import javax.print.attribute.PrintRequestAttributeSet;
import javax.print.attribute.standard.Copies;
import javax.print.attribute.standard.JobName;
import javax.print.attribute.standard.Sides;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.printing.PDFPageable;

public final class DocumentPrinter {
    private DocumentPrinter() {
    }

    public static List<PrintService> printers() {
        List<PrintService> all = new ArrayList<>(List.of(PrintServiceLookup.lookupPrintServices(null, null)));
        PrintService preferred = PrintServiceLookup.lookupDefaultPrintService();
        if (preferred != null && all.remove(preferred))
            all.add(0, preferred);
        return all;
    }

    public static List<Integer> pages(String choice, int count) {
        TreeSet<Integer> pages = new TreeSet<>();
        if (choice.isBlank()) {
            for (int i = 0; i < count; i++)
                pages.add(i);
            return List.copyOf(pages);
        }
        for (String part : choice.split("[,;]")) {
            String[] ends = part.trim().split("\\s*-\\s*", -1);
            if (ends.length > 2)
                throw new IllegalArgumentException(part);
            int first = Integer.parseInt(ends[0].trim());
            int last = Integer.parseInt(ends[ends.length - 1].trim());
            if (first < 1 || last < first || first > count)
                throw new IllegalArgumentException(part);
            for (int i = first; i <= Math.min(last, count); i++)
                pages.add(i - 1);
        }
        return List.copyOf(pages);
    }

    public static void print(Path pdf, String name, PrintService printer, List<Integer> pages, int copies,
            boolean twoSided) throws IOException, PrinterException {
        try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
            PDFPageable all = new PDFPageable(doc);
            Book book = new Book();
            for (int page : pages)
                book.append((graphics, format, i) -> all.getPrintable(page).print(graphics, format, page),
                        all.getPageFormat(page));
            PrinterJob job = PrinterJob.getPrinterJob();
            job.setPrintService(printer);
            job.setPageable(book);
            PrintRequestAttributeSet options = new HashPrintRequestAttributeSet();
            options.add(new JobName(name, null));
            options.add(new Copies(copies));
            options.add(twoSided ? Sides.TWO_SIDED_LONG_EDGE : Sides.ONE_SIDED);
            job.print(options);
        }
    }
}
