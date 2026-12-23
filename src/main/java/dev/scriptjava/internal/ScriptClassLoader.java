package dev.scriptjava.internal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Holds one loaded version of a script or of shared code. A reload makes a new one, so static fields start over. */
public final class ScriptClassLoader extends ClassLoader {
	private final Map<String, CompiledClass> classes;

	public ScriptClassLoader(Map<String, CompiledClass> classes, ClassLoader parent) {
		super(parent);
		this.classes = classes;
	}

	/** For code that scripts share: they can use everything in it that isn't private. */
	public static ScriptClassLoader shared(Map<String, CompiledClass> classes, ClassLoader parent) {
		Map<String, CompiledClass> open = new HashMap<>(classes);
		open.replaceAll((name, type) -> PublicClass.of(type));
		return new ScriptClassLoader(open, parent);
	}

	/** The file one of its own classes is in, or null when it doesn't have that class. */
	public String fileOf(String className) {
		CompiledClass type = classes.get(className);
		return type == null ? null : type.file();
	}

	/** The classes that aren't inside another class, sorted by name. */
	public List<Class<?>> topLevelClasses() throws ClassNotFoundException {
		List<Class<?>> found = new ArrayList<>();
		for (String name : new TreeSet<>(classes.keySet())) {
			Class<?> type = loadClass(name);
			if (type.getEnclosingClass() == null) found.add(type);
		}
		return found;
	}

	/** Its own classes go first, so a plugin that has one with the same name doesn't get in the way. */
	@Override
	protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
		CompiledClass type = classes.get(name);
		if (type == null) return super.loadClass(name, resolve);
		synchronized (getClassLoadingLock(name)) {
			Class<?> loaded = findLoadedClass(name);
			return loaded != null ? loaded : defineClass(name, type.bytes(), 0, type.bytes().length);
		}
	}
}
