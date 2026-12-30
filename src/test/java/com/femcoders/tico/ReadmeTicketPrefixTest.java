package com.femcoders.tico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class ReadmeTicketPrefixTest {

    private static List<String> readme() throws Exception {
        return Files.readAllLines(Path.of("README.md"));
    }

    @Test
    void should_document_the_tic_prefix_for_the_ticket_subject() throws Exception {
        List<String> lines = readme();

        assertEquals(4, lines.stream().filter(l -> l.contains("[TIC-")).count());
        assertFalse(lines.stream().anyMatch(l -> l.contains("[TICO-")), "README still shows [TICO-");
    }

    @Test
    void should_say_search_accepts_both_prefixes_and_only_new_tickets_use_tic() throws Exception {
        String listing = readme().stream().filter(l -> l.startsWith("| GET    | `/api/tickets`")).findFirst().orElseThrow();

        assertTrue(listing.contains("TIC-") && listing.contains("TICO-"));
        assertTrue(listing.contains("nuevos"), "must say that only new tickets use TIC-");
    }
}
