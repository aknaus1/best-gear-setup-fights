package com.bestgearsetupfights;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * The engine in data/ and calc/ is mirrored from Best Gear Setup by tools/sync_engine.py, never edited here: each
 * mirrored file must still match the hash the tool wrote. Change the engine in Best Gear Setup and sync again.
 */
public class EngineMirrorTest
{
	/** Our own files inside the mirrored packages. */
	private static final List<String> OURS = List.of("src/main/java/com/bestgearsetupfights/calc/EngineAccess.java",
		"src/main/java/com/bestgearsetupfights/data/MonsterCatalog.java");

	private static Map<String, String> manifest() throws Exception
	{
		Map<String, String> hashes = new HashMap<>();
		for (String line : Files.readAllLines(Paths.get("tools/engine-manifest.txt"), StandardCharsets.UTF_8))
		{
			if (!line.isEmpty() && !line.startsWith("#"))
			{
				String[] parts = line.split(" {2}", 2);
				hashes.put(parts[1], parts[0]);
			}
		}
		return hashes;
	}

	private static String sha256(Path path) throws Exception
	{
		byte[] bytes = Files.readAllBytes(path);
		if (!path.toString().endsWith(".gz") && !path.toString().endsWith(".png"))
		{
			// The tool writes LF; a checkout with CRLF line endings is the same file.
			bytes = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8);
		}
		StringBuilder hex = new StringBuilder();
		for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes))
		{
			hex.append(String.format("%02x", b));
		}
		return hex.toString();
	}

	@Test
	public void mirroredFilesAreUnchanged() throws Exception
	{
		Map<String, String> manifest = manifest();
		assertTrue(manifest.size() > 50);
		for (Map.Entry<String, String> file : manifest.entrySet())
		{
			Path path = Paths.get(file.getKey());
			assertTrue(file.getKey() + " is missing; run tools/sync_engine.py", Files.isRegularFile(path));
			assertEquals(file.getKey() + " differs from the mirror: change it in Best Gear Setup and sync again",
				file.getValue(), sha256(path));
		}
	}

	@Test
	public void mirroredPackagesHoldOnlyMirroredFiles() throws Exception
	{
		Map<String, String> manifest = manifest();
		for (String pkg : new String[]{"data", "calc"})
		{
			try (Stream<Path> files = Files.list(Paths.get("src/main/java/com/bestgearsetupfights", pkg)))
			{
				List<String> extra = files.map(path -> path.toString().replace('\\', '/'))
					.filter(path -> !manifest.containsKey(path) && !OURS.contains(path)).collect(Collectors.toList());
				assertTrue("Not from the mirror: " + extra, extra.isEmpty());
			}
		}
	}

	@Test
	public void engineVersionIsACommit() throws Exception
	{
		assertTrue(new String(Files.readAllBytes(Paths.get("ENGINE_VERSION")), StandardCharsets.UTF_8).trim()
			.matches("[0-9a-f]{40}"));
	}
}
