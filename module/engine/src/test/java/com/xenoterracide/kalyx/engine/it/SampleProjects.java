// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.it;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Materializes the Canonical, Sibling, Nested, Image-Pinned, Image-Only, Stax-Pinned, and
 * Stax-Only Sample Projects the build integration tests use.
 */
public final class SampleProjects {

  /** The Nested Sample Project's pom with its subproject declared the explicit Maven way. */
  public static final String DECLARED_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>nested-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
    <modules>
      <module>modules/com.example.nested</module>
    </modules>
  </project>
  """;

  private static final String BOM_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>app-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
    <dependencyManagement>
      <dependencies>
        <dependency>
          <groupId>org.apache.commons</groupId>
          <artifactId>commons-lang3</artifactId>
          <version>3.18.0</version>
        </dependency>
      </dependencies>
    </dependencyManagement>
  </project>
  """;

  private static final String MINIMAL_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>nested-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
  </project>
  """;

  /** The Image-Pinned Sample Project's pom: one pin jig locates, one the BOM names. */
  private static final String IMAGE_PINNED_BOM_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>image-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
    <dependencyManagement>
      <dependencies>
        <dependency>
          <groupId>org.apache.commons</groupId>
          <artifactId>commons-lang3</artifactId>
          <version>3.18.0</version>
        </dependency>
        <dependency>
          <groupId>org.apache.maven</groupId>
          <artifactId>maven-model</artifactId>
          <version>3.10.2</version>
          <classifier>org.apache.maven.v3.model</classifier>
        </dependency>
      </dependencies>
    </dependencyManagement>
  </project>
  """;

  /** The Stax-Pinned Sample Project's pom: one pin jig locates, one the BOM names. */
  private static final String STAX_BOM_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>stax-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
    <dependencyManagement>
      <dependencies>
        <dependency>
          <groupId>org.apache.commons</groupId>
          <artifactId>commons-lang3</artifactId>
          <version>3.18.0</version>
        </dependency>
        <dependency>
          <groupId>org.codehaus.woodstox</groupId>
          <artifactId>stax2-api</artifactId>
          <version>4.3.0</version>
          <classifier>org.codehaus.stax2</classifier>
        </dependency>
      </dependencies>
    </dependencyManagement>
  </project>
  """;

  /** The Stax-Only Sample Project's pom: its only pin the BOM names, so no lookup runs. */
  private static final String STAX_ONLY_BOM_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>stax-only-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
    <dependencyManagement>
      <dependencies>
        <dependency>
          <groupId>org.codehaus.woodstox</groupId>
          <artifactId>stax2-api</artifactId>
          <version>4.3.0</version>
          <classifier>org.codehaus.stax2</classifier>
        </dependency>
      </dependencies>
    </dependencyManagement>
  </project>
  """;

  /** The Image-Only Sample Project's pom: the one pin the BOM names and the image loads. */
  private static final String IMAGE_ONLY_BOM_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>model-only-parent</artifactId>
    <version>1.0.0</version>
    <packaging>pom</packaging>
    <dependencyManagement>
      <dependencies>
        <dependency>
          <groupId>org.apache.maven</groupId>
          <artifactId>maven-model</artifactId>
          <version>3.10.2</version>
          <classifier>org.apache.maven.v3.model</classifier>
        </dependency>
      </dependencies>
    </dependencyManagement>
  </project>
  """;

  private static final String NESTED_MODULE_INFO = """
  module com.example.nested {
  }
  """;

  private static final String MODULE_INFO = """
  module com.example.app {
    requires org.apache.commons.lang3;
  }
  """;

  private static final String GREETER = """
  package com.example.app;

  class Greeter {
    String greet() {
      return "hello";
    }
  }
  """;

  private static final String MODEL_MODULE_INFO = """
  module com.example.model {
    requires org.apache.maven.v3.model;
    requires org.apache.commons.lang3;
  }
  """;

  private static final String MODEL_ONLY_MODULE_INFO = """
  module com.example.model {
    requires org.apache.maven.v3.model;
  }
  """;

  private static final String MODEL_GREETER = """
  package com.example.model;

  class Greeter {
    String id(org.apache.maven.model.Model model) {
      return model.getId();
    }
  }
  """;

  private static final String STAX_MODULE_INFO = """
  module com.example.stax {
    requires org.codehaus.stax2;
    requires org.apache.commons.lang3;
  }
  """;

  private static final String STAX_ONLY_MODULE_INFO = """
  module com.example.stax {
    requires org.codehaus.stax2;
  }
  """;

  private static final String STAX_GREETER = """
  package com.example.stax;

  class Greeter {
    String factory() {
      return org.codehaus.stax2.XMLInputFactory2.class.getName();
    }
  }
  """;

  private static final String DEP_MODULE_INFO = """
  module com.example.dep {
    requires com.example.provider;
  }
  """;

  private static final String PROVIDER_MODULE_INFO = """
  module com.example.provider {
    exports com.example.provider;
  }
  """;

  private static final String PROVIDER_TEXT = """
  package com.example.provider;

  public class Text {
    public static String message() {
      return "hello from the provider";
    }
  }
  """;

  private static final String DEP_GREETER = """
  package com.example.dep;

  import com.example.provider.Text;

  class Greeter {
    String greet() {
      return Text.message();
    }
  }
  """;

  private SampleProjects() {}

  /**
   * Writes the Canonical Sample Project's files, without a {@code kalyx.lock}.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeTo(Path dir) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), BOM_POM);
    Files.createDirectories(root.resolve("com.example.app/src/main/java/com/example/app"));
    Files.writeString(root.resolve("com.example.app/src/main/java/module-info.java"), MODULE_INFO);
    Files.writeString(root.resolve("com.example.app/src/main/java/com/example/app/Greeter.java"), GREETER);
    return root;
  }

  /**
   * Writes the Image-Pinned Sample Project's files, without a {@code kalyx.lock}: a module whose
   * pinned dependency the BOM names and the running image already loads, beside one jig locates.
   * The image resolves the named pin only because the engine itself depends on maven-model: the
   * test JVM's boot layer loads it. If that dependency leaves the engine, this project exercises
   * the external path instead.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeImagePinnedTo(Path dir) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), IMAGE_PINNED_BOM_POM);
    var module = root.resolve("com.example.model/src/main/java");
    var source = module.resolve("com/example/model");
    Files.createDirectories(source);
    Files.writeString(module.resolve("module-info.java"), MODEL_MODULE_INFO);
    Files.writeString(source.resolve("Greeter.java"), MODEL_GREETER);
    return root;
  }

  /**
   * Writes the Image-Only Sample Project's files, without a {@code kalyx.lock}: a module whose
   * only pinned dependency the BOM names and the running image already loads. The image resolves
   * the pin only because the engine itself depends on maven-model: the test JVM's boot layer
   * loads it. If that dependency leaves the engine, this project exercises the external path
   * instead.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeImageOnlyTo(Path dir) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), IMAGE_ONLY_BOM_POM);
    var module = root.resolve("com.example.model/src/main/java");
    var source = module.resolve("com/example/model");
    Files.createDirectories(source);
    Files.writeString(module.resolve("module-info.java"), MODEL_ONLY_MODULE_INFO);
    Files.writeString(source.resolve("Greeter.java"), MODEL_GREETER);
    return root;
  }

  /**
   * Writes the Stax-Pinned Sample Project's files, without a {@code kalyx.lock}: a module whose
   * pinned dependency the BOM names and jig cannot locate, so the build must seed its relocation.
   * The BOM also pins commons-lang3, which jig locates, beside the named pin.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeStaxTo(Path dir) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), STAX_BOM_POM);
    var module = root.resolve("com.example.stax/src/main/java");
    var source = module.resolve("com/example/stax");
    Files.createDirectories(source);
    Files.writeString(module.resolve("module-info.java"), STAX_MODULE_INFO);
    Files.writeString(source.resolve("Greeter.java"), STAX_GREETER);
    return root;
  }

  /**
   * Writes the Stax-Only Sample Project's files, without a {@code kalyx.lock}: a module whose only
   * pinned dependency the BOM names and jig cannot locate. Every entry declares its name, so no
   * lookup runs and the seed itself must create jig's location cache.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeStaxOnlyTo(Path dir) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), STAX_ONLY_BOM_POM);
    var module = root.resolve("com.example.stax/src/main/java");
    var source = module.resolve("com/example/stax");
    Files.createDirectories(source);
    Files.writeString(module.resolve("module-info.java"), STAX_ONLY_MODULE_INFO);
    Files.writeString(source.resolve("Greeter.java"), STAX_GREETER);
    return root;
  }

  /**
   * Writes the Sibling Sample Project's files, without a {@code kalyx.lock}: a dependent whose
   * directory sorts before its provider's, so an alphabetical compile order cannot build it.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeSiblingsTo(Path dir) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), BOM_POM);
    Files.createDirectories(root.resolve("com.example.dep/src/main/java/com/example/dep"));
    Files.writeString(root.resolve("com.example.dep/src/main/java/module-info.java"), DEP_MODULE_INFO);
    Files.writeString(root.resolve("com.example.dep/src/main/java/com/example/dep/Greeter.java"), DEP_GREETER);
    Files.createDirectories(root.resolve("com.example.provider/src/main/java/com/example/provider"));
    Files.writeString(root.resolve("com.example.provider/src/main/java/module-info.java"), PROVIDER_MODULE_INFO);
    Files.writeString(root.resolve("com.example.provider/src/main/java/com/example/provider/Text.java"), PROVIDER_TEXT);
    return root;
  }

  /**
   * Writes the Nested Sample Project's files, without a {@code kalyx.lock}: one subproject inside
   * a container directory, its pom declaring nothing.
   *
   * @param dir the directory the project is written into
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeNestedTo(Path dir) throws IOException {
    return writeNestedTo(dir, MINIMAL_POM);
  }

  /**
   * Writes the Nested Sample Project's files with the given pom, without a {@code kalyx.lock}.
   *
   * @param dir the directory the project is written into
   * @param pom the project's BOM pom content
   * @return the project root, {@code dir} itself
   * @throws IOException when the files cannot be written
   */
  public static Path writeNestedTo(Path dir, String pom) throws IOException {
    var root = dir.toAbsolutePath().normalize();
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(root.resolve(".config/klx/pom.xml"), pom);
    var source = root.resolve("modules/com.example.nested/src/main/java");
    Files.createDirectories(source);
    Files.writeString(source.resolve("module-info.java"), NESTED_MODULE_INFO);
    return root;
  }
}
