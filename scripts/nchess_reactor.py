"""Validate the exact NeitzelLib file repository. Offline, no publishing credentials."""
import hashlib
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET
import zipfile

JAVADOC_NOTICES = {"legal/" + name for name in (
    "LICENSE", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION",
    "dejavufonts.md", "jquery.md", "jqueryUI.md")}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def verify_reactor(folder, project):
    """Match the parent, all declared modules, attachments, metadata and checksum sidecars."""
    require(folder.is_dir() and not folder.is_symlink(), "invalid staging folder")
    files = set()
    for path in folder.rglob("*"):
        require(not path.is_symlink(), f"unexpected link: {path}")
        if not path.is_dir():
            require(path.is_file() and path.stat().st_size, f"invalid file: {path}")
            files.add(path)
    parent = ET.parse(project / "pom.xml")
    group = parent.findtext("{*}groupId")
    version = parent.findtext("{*}version")
    require(group == "de.neitzel.lib" and re.fullmatch(r"\d+\.\d+\.\d+(-SNAPSHOT)?", version or ""),
            "unexpected reactor coordinates")
    modules = [e.text for e in parent.findall("{*}modules/{*}module")]
    require({"chess", "chessfx"} <= set(modules) and len(modules) == len(set(modules)),
            "incomplete or duplicate module declaration")
    expected = set()
    stamps = set()
    for name in ["neitzellib", *modules]:
        require(re.fullmatch(r"[a-z0-9-]+", name) and modules.count("neitzellib") == 0,
                "review changed reactor structure")
        pom = project / ("" if name == "neitzellib" else name) / "pom.xml"
        source = ET.parse(pom)
        require(source.findtext("{*}artifactId") == name, f"unexpected artifact: {pom}")
        package = folder / "de/neitzel/lib" / name
        target = package / version

        def metadata(parent_dir):
            path = parent_dir / "maven-metadata.xml"
            expected.add(path)
            doc = ET.parse(path)
            require(doc.findtext("groupId") == group and doc.findtext("artifactId") == name,
                    f"metadata mismatch: {path}")
            return doc

        doc = metadata(package)
        require([e.text for e in doc.findall("versioning/versions/version")] == [version],
                f"wrong version: {name}")
        suffixes = {("", "pom")}
        if name != "neitzellib":
            suffixes.update({("", "jar"), ("javadoc", "jar")})
        value = version
        if version.endswith("-SNAPSHOT"):
            doc = metadata(target)
            stamp = doc.findtext("versioning/snapshot/timestamp") or ""
            number = doc.findtext("versioning/snapshot/buildNumber") or ""
            require(doc.findtext("version") == version and re.fullmatch(r"\d{8}\.\d{6}", stamp)
                    and re.fullmatch(r"[1-9]\d*", number), f"invalid snapshot: {name}")
            stamps.add((stamp, number))
            value = version.removesuffix("SNAPSHOT") + stamp + "-" + number
            entries = doc.findall("versioning/snapshotVersions/snapshotVersion")
            require(len(entries) == len(suffixes) and
                    {(e.findtext("classifier", ""), e.findtext("extension")) for e in entries} == suffixes
                    and all(e.findtext("value") == value for e in entries), f"snapshot mismatch: {name}")
        for classifier, ext in suffixes:
            file = target / (f"{name}-{value}" + ("-" + classifier if classifier else "") + "." + ext)
            expected.add(file)
            if ext == "pom":
                require(file.read_bytes() == pom.read_bytes(), f"changed POM: {file}")
            else:
                with zipfile.ZipFile(file) as jar:
                    names = jar.namelist()
                    require(len(names) == len(set(names)) and jar.testzip() is None,
                            f"duplicate or damaged entries: {file}")
                    if classifier == "javadoc":
                        require(JAVADOC_NOTICES <= set(names)
                                and all(jar.read(n).strip() for n in JAVADOC_NOTICES),
                                f"incomplete Javadoc notices: {file}")
                    if name not in ("chess", "chessfx"):
                        continue
                    require(jar.namelist().count("META-INF/LICENSE.md") == 1 and
                            jar.read("META-INF/LICENSE.md") == (project / "LICENSE.md").read_bytes(),
                            f"missing or incorrect notice: {file}")
                    require(not any(n.lower().endswith((".dll", ".exe", ".jar", ".zip", ".jmod"))
                                    for n in jar.namelist()), f"unexpected bundled dependency: {file}")
    require(len(stamps) <= 1, "mixed snapshot builds")
    # These are Maven's legacy sidecars. The signed inventory separately uses SHA-256.
    for file in tuple(expected):
        for algo in ("sha1", "md5"):
            sidecar = Path(str(file) + "." + algo)
            expected.add(sidecar)
            with file.open("rb") as stream:
                checksum = hashlib.file_digest(stream, lambda: hashlib.new(algo, usedforsecurity=False))
            require(sidecar.read_text().strip() == checksum.hexdigest(), f"wrong checksum: {sidecar}")
    require(files == expected, f"unexpected reactor contents: {sorted(files ^ expected)[:3]}")
    return sorted(files)


if __name__ == "__main__":
    root = Path(sys.argv[1])
    paths = verify_reactor(root, Path.cwd())
    digest = hashlib.sha256()
    for path in paths:
        with path.open("rb") as stream:
            sha = hashlib.file_digest(stream, "sha256").hexdigest()
        digest.update(f"{sha}  {path.relative_to(root).as_posix()}\n".encode())
    print(f"Private staging only: {len(paths)} files, SHA-256 {digest.hexdigest()}")
