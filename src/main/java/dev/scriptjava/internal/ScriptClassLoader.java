package dev.scriptjava.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Holds one loaded version of a script. A reload makes a new one, so the script's static fields start over. */
public final class ScriptClassLoader extends ClassLoader {
	private final Map<String, byte[]> classes;

	public ScriptClassLoader(Map<String, byte[]> classes, ClassLoader parent) {
		super(parent);
		this.classes = classes;
	}

	public boolean owns(String className) {
		return classes.containsKey(className);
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

	/** The script's own classes go first, so a plugin that has one with the same name doesn't get in the way. */
	@Override
	protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
		byte[] bytes = classes.get(name);
		if (bytes == null) return super.loadClass(name, resolve);
		synchronized (getClassLoadingLock(name)) {
			Class<?> loaded = findLoadedClass(name);
			return loaded != null ? loaded : defineClass(name, bytes, 0, bytes.length);
		}
	}
}
