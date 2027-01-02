# Source provenance review

Review date: 2 January 2027

Scope: Send App to TV stable candidate commit `2a047ff7ee9301e891f58ebc767492e81f1f6f61`. This is a technical screening record, not a clean-room certification, ownership determination, or legal opinion.

## Evidence reviewed

- The archived upstream DropTV baseline, imported as commit `2b36beb` in the historical Git bundle, contains 58 files under `app/src/`.
- The archived historical v2.1.1 snapshot contains 148 files under `app/src/`.
- The candidate's GitHub tree lists 183 files under `app/src/` (93 Java, 86 XML, two text, one Markdown, and one PNG). All 183 were verified against their Git blob IDs: 180 files matched the saved v3.4.0-preview source snapshot; the three differences were retrieved directly from the candidate commit (`StorageFolderPicker.java`, `FileBrowserRulesTest.java`, and `LocalTreePathsTest.java`).
- The owner-supplied TV Keyboard v3.0.3 source archive and project integration notices were available. The owner has identified this as their own earlier project.

## Results

| Check | Result |
| --- | --- |
| Exact byte matches between baseline and candidate app source | 0 |
| Exact byte matches between v2.1.1 source and candidate | 37; all corresponding historical paths were absent from the baseline |
| Same-named Java paths carried from v2.1.1, accounting for package rename | 38 paths absent from baseline; six paths also present in baseline |
| Java baseline screening | Only the XAPK test helper produced at least five overlapping 40-token windows between a file pair |
| Vector path screening | No exact nontrivial vector path-data matches after whitespace normalization |
| XML screening | Common manifest declarations, Android vector declarations and widget-style structure; style names, Android properties and standard layout attributes require context, not automatic attribution |

The six same-named Java paths present in the baseline are Documents, Endpoint, EventLog, MainActivity, PhoneApps and TransferService. They did not meet the Java screening threshold. The remaining same-named Java paths were introduced in later historical versions, including discovery, terminal, Wi-Fi send/receive, appearance, file browser and XAPK support. Path history supports their classification as additions; it does not establish authorship of every line.

The XAPK match is concentrated in the ZIP-fixture writer in the test suite: standard Java stream creation, a loop over entry pairs, entry creation/writing and closure. The candidate does not copy an entire upstream test file. The matching routine is not part of the shipping app runtime. No production or test code was changed just to reduce a numerical similarity score.

## Limitations and maintenance recommendation

Byte equality and token-window checks cannot establish independent creation or detect every adapted expression, semantic similarity, asset origin or third-party dependency obligation. This screening does not certify all code as independently authored. In particular, retains from the historical additions, external assets, source archive provenance and third-party dependency terms should be assessed as appropriate. The MIT license covers only material the owner can license; retain THIRD-PARTY.md and the Apache notice. Do not treat a package rename, styling changes or a new MIT notice as retroactive relicensing.

The archived baseline contains no separate license file identified by this review; the upstream GitHub repository's license metadata was null when queried. Permission to distribute earlier DropTV-derived releases has not been established. The repository still lists 25 published historical releases in the v1.x/v2.x range. A separate legacy-rights review is needed even if the current implementation is independently developed.

Recommended: retain the existing verified v3.4.0 draft without replacing its APK or changing its target. Preserve historical artifacts and Git history in a private owner-controlled archive, if the owner approves moving them, or obtain appropriate redistribution permission for the legacy material. Do not delete tags, change release visibility, or rewrite repository history automatically. A separate clean public repository or a consciously planned history migration may be appropriate if the old history cannot remain public.

## Reproduce the screening

From the project checkout, with Python 3 and Git installed, point the following command at the archived historical Git repository (not a new download of upstream):

```sh
python tools/source_provenance.py --baseline-repo PATH_TO_HISTORICAL_GIT_REPO --candidate .
```

The script prints counts and file paths only; it does not publish, modify, or reproduce source content. Use a checkout of the reviewed commit for comparable results, and exclude any generated/untracked source files. Complete manual review remains separate from the script.
