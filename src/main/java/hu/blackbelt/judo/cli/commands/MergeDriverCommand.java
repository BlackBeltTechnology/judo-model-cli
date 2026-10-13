package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.mutation.ModelSnapshots;
import hu.blackbelt.judo.cli.mutation.ModelVersioning;
import hu.blackbelt.judo.meta.esm.runtime.EsmModelCompare;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Git merge driver for ESM models: a three-way, state-based merge with EMF Compare
 * ({@link EsmModelCompare#merge}). Transactions are never replayed.
 *
 * <p>Register once per repository:
 * <pre>
 *   git config merge.judo-esm.driver "java -jar judo-model-cli.jar merge-driver %O %A %B"
 *   echo "*.model merge=judo-esm" &gt;&gt; .gitattributes
 * </pre>
 * Exit 0: ours ({@code %A}) holds the merged model. Exit 1: REAL conflicts were found;
 * they are listed, the conflicting values in ours stay unchanged and git marks the file
 * as conflicted. Exit 2: an input could not be loaded or the result could not be saved.
 *
 * <p>Runs locally (no daemon): it only touches the three files git passes in.
 */
@Command(
    name = "merge-driver",
    description = "Three-way merge of ESM model files (git merge driver: %O %A %B)",
    mixinStandardHelpOptions = true
)
public class MergeDriverCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Parameters(index = "0", description = "Merge base (%O)")
    private Path base;

    @Parameters(index = "1", description = "Ours (%A); receives the merged result")
    private Path ours;

    @Parameters(index = "2", description = "Theirs (%B)")
    private Path theirs;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        URI uri = URI.createFileURI(ours.toAbsolutePath().toString());
        Resource baseRes;
        Resource oursRes;
        Resource theirsRes;
        try {
            baseRes = ModelVersioning.loadFile(base, uri);
            oursRes = ModelVersioning.loadFile(ours, uri);
            theirsRes = ModelVersioning.loadFile(theirs, uri);
        } catch (Exception e) {
            err.println("error could not load a merge input: " + e.getMessage());
            return 2;
        }
        EsmModelCompare.MergeResult result = EsmModelCompare.merge(baseRes, oursRes, theirsRes);
        try {
            Files.write(ours, ModelSnapshots.bytes(oursRes));
        } catch (Exception e) {
            err.println("error could not write the merged model: " + e.getMessage());
            return 2;
        }
        out.println("merged " + result.mergedChangeCount() + " change(s)");
        if (result.hasConflicts()) {
            for (String c : result.conflicts()) {
                err.println("conflict " + c);
            }
            err.println("fix resolve with update/--set on the merged model, then save");
            return 1;
        }
        return 0;
    }
}
