package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.create;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.update;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Slice 0c: folded commit summary for create / change / delete / move / reorder. */
class CommitSummaryTest {

    @TempDir
    Path dir;

    private void git(String... args) {
        var r = ModelVersioning.git(dir, args);
        assertTrue(r.ok(), String.join(" ", args) + ": " + r.out());
    }

    @Test
    void summaryFoldsEachKindOfChange() throws Exception {
        assumeTrue(ModelVersioning.git(Path.of("."), "--version").ok());
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "A"));
            create(f, "EntityType", in("container", "M::entities", "name", "B"));
            create(f, "EntityType", in("container", "M::entities", "name", "C"));
            create(f, "EntityType", in("container", "M::entities", "name", "Gone"));
            git("init", "-q", "-b", "main");
            git("config", "user.email", "t@t");
            git("config", "user.name", "t");
            Path file = dir.resolve("app.model");
            Files.write(file, f.bytes());
            git("add", "app.model");
            git("commit", "-qm", "base");

            var steps = List.of(
                create(f, "EntityType", in("container", "M::entities", "name", "New")),
                update(f, "EntityType", "A", in("abstract", true)),
                f.run("mutation { delete(fqn: \"M::entities::Gone\") { success message } }"),
                f.run("mutation { move(fqn: \"M::entities::C\", input: { index: 0 }) { success message } }"));
            for (var s : steps) assertTrue(!s.has("errors") && s.path("data").elements().next().path("success").asBoolean(), s.toString());

            List<String> changes = ModelVersioning.changesSinceHead(file, f.esm.getResource());
            String all = String.join("\n", changes);
            assertTrue(all.contains("created EntityType M::entities::New"), all);
            assertTrue(all.contains("M::entities::A") && all.contains("abstract"), all);
            assertTrue(all.contains("deleted EntityType M::entities::Gone"), all);
            assertTrue(all.contains("reordered M::entities::"), "reorder appears: " + all);
            assertEquals(changes.size(), changes.stream().distinct().count(), "folded: no duplicate lines");
            // the auto-created Mapping of New is folded into its parent line
            assertTrue(changes.stream().noneMatch(c -> c.contains("created Mapping")), all);

            String msg = ModelVersioning.commitMessage(List.of("create New"), changes);
            assertTrue(msg.startsWith("create New"), msg);
            assertTrue(msg.contains("Changes:"), msg);
        }
    }
}
