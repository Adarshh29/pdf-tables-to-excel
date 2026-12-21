package net.adarshsingh.pdftoexcel;

import net.adarshsingh.pdftoexcel.cli.CommandLineConverter;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The starting point of the program.
 *
 * The same .jar file can run in two ways:
 *   1. As a web server that ChatGPT talks to (the default):
 *        java -jar target/pdf-to-excel.jar
 *   2. As a one-off command on your own computer, with no server at all:
 *        java -jar target/pdf-to-excel.jar convert samples/bank-statement.pdf
 */
@SpringBootApplication
@ConfigurationPropertiesScan   // finds AppProperties and fills it from application.properties
@EnableScheduling              // lets the clean-up job run every few minutes
public class PdfToExcelApplication {

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("convert")) {
            // Command-line mode: skip Spring entirely, convert one file and stop.
            int exitCode = CommandLineConverter.run(args);
            System.exit(exitCode);
        }
        SpringApplication.run(PdfToExcelApplication.class, args);
    }
}
