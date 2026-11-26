package org.jboss.pnc.jshim.backend.tools;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ToolFactoryTest {

    @Test
    void mavenIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(MavenTool.class, ToolFactory.getTool("maven"));
    }

    @Test
    void gradleIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(GradleTool.class, ToolFactory.getTool("gradle"));
    }

    @Test
    void nodejsIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(NodeTool.class, ToolFactory.getTool("nodejs"));
    }

    @Test
    void npmIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(NpmTool.class, ToolFactory.getTool("npm"));
    }

    @Test
    void yarnIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(YarnTool.class, ToolFactory.getTool("yarn"));
    }

    @Test
    void sbtIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(SbtTool.class, ToolFactory.getTool("sbt"));
    }

    @Test
    void golangIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(GolangTool.class, ToolFactory.getTool("golang"));
    }

    @Test
    void mxIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(MxTool.class, ToolFactory.getTool("mx"));
    }

    @Test
    void javaIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(JavaTool.class, ToolFactory.getTool("java"));
    }

    @Test
    void antIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(AntTool.class, ToolFactory.getTool("ant"));
    }

    @Test
    void kotlinIsRegistered() throws ToolFactory.ToolNotFoundException {
        assertInstanceOf(KotlinTool.class, ToolFactory.getTool("kotlin"));
    }

    @Test
    void unknownToolIsNotFound() {
        assertThrows(ToolFactory.ToolNotFoundException.class, () -> ToolFactory.getTool("unknown"));
    }
}
