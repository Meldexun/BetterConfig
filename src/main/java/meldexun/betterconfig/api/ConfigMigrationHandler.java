package meldexun.betterconfig.api;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

import net.minecraft.launchwrapper.Launch;

import meldexun.betterconfig.api.tree.IConfigCategory;
import meldexun.betterconfig.api.tree.IConfigContext;
import meldexun.betterconfig.api.tree.IConfigElement;
import meldexun.betterconfig.api.tree.IConfigList;
import meldexun.betterconfig.api.tree.IConfigValue;

/**
 * Methods to migrate old config files, passed to {@link BetterConfig.AfterRead} callbacks that have a fourth parameter
 * of this type.
 * <p>
 * When a method can't do something, e.g. because an element doesn't exist, it passes an {@link ErrorType} and a message to the
 * {@linkplain #setErrorHandler(ErrorHandler) error handler}, which decides whether the migration crashes or
 * the method skips what it couldn't do. Methods with a return value then return null. The error handler is
 * {@link ErrorHandler#DEFAULT} unless changed. Use {@link #withErrorHandler(ErrorHandler)} to use a
 * different one for single calls:
 *
 * <pre>
 * migration.withErrorHandler(ErrorHandler.THROW).renameElement(config, "Old Name", "New Name");
 * </pre>
 * <p>
 * Category and list parameters may be null, e.g. the result of {@link #getNestedCategory(IConfigCategory, String...)}
 * for a category that doesn't exist. That is handled like a missing element.
 */
public class ConfigMigrationHandler<T extends IConfigContext<T>> {

	private static final Logger LOGGER = LogManager.getLogger("betterconfig");

	/**
	 * What a {@link ConfigMigrationHandler} method couldn't do.
	 */
	public enum ErrorType {
		/** An element or category doesn't exist, which is normal when the file is new or older than the entry. */
		MISSING,
		/** The target name of an element or category is already taken. */
		ALREADY_EXISTS,
		/** An element exists but isn't of the expected kind, e.g. a single value instead of a list. */
		WRONG_TYPE,
		/** An entry of a list or a value can't be read, e.g. a {@code key=value} entry without {@code =}. */
		INVALID_ENTRY
	}

	/**
	 * Decides what happens when a {@link ConfigMigrationHandler} method can't do something. Throwing crashes the
	 * migration. Returning makes the method skip what it couldn't do, methods with a return value then return null.
	 */
	@FunctionalInterface
	public interface ErrorHandler {

		/**
		 * Throws a {@link ConfigMigrationException} for every error.
		 */
		ErrorHandler THROW = (type, message) -> {
			throw new ConfigMigrationException(type, message);
		};

		/**
		 * Logs every error as a warning.
		 */
		ErrorHandler WARN = (type, message) -> LOGGER.warn("{}: {}", type, message);

		/**
		 * Ignores every error.
		 */
		ErrorHandler IGNORE = (type, message) -> {
		};

		/**
		 * Only logs {@link ErrorType#MISSING} errors at debug level, because a new file or a file older than an entry
		 * doesn't contain it. Other errors throw in a development environment and are logged as warnings otherwise.
		 */
		ErrorHandler DEFAULT = (type, message) -> {
			if (type == ErrorType.MISSING) {
				LOGGER.debug("{}: {}", type, message);
			} else if (isDev()) {
				THROW.handle(type, message);
			} else {
				WARN.handle(type, message);
			}
		};

		void handle(ErrorType type, String message);

	}

	private final T context;
	@Nullable
	private final ArtifactVersion fileVersion;
	private ErrorHandler errorHandler;

	public ConfigMigrationHandler(T context, @Nullable ArtifactVersion fileVersion) {
		this(context, fileVersion, ErrorHandler.DEFAULT);
	}

	public ConfigMigrationHandler(T context, @Nullable ArtifactVersion fileVersion, ErrorHandler errorHandler) {
		this.context = context;
		this.fileVersion = fileVersion;
		this.errorHandler = errorHandler;
	}

	public T getContext() {
		return this.context;
	}

	/**
	 * @return the version of the file, or null if the file has no version
	 */
	@Nullable
	public ArtifactVersion getFileVersion() {
		return this.fileVersion;
	}

	/**
	 * @return true if the file version is older than the given version or the file has no version
	 */
	public boolean isOlderThan(String version) {
		return this.fileVersion == null || this.fileVersion.compareTo(new DefaultArtifactVersion(version)) < 0;
	}

	public ErrorHandler getErrorHandler() {
		return this.errorHandler;
	}

	public void setErrorHandler(ErrorHandler errorHandler) {
		this.errorHandler = errorHandler;
	}

	/**
	 * @return a migration handler for the same file that uses the given error handler. Changing the error handler of
	 * either doesn't affect the other
	 */
	public ConfigMigrationHandler<T> withErrorHandler(ErrorHandler errorHandler) {
		return new ConfigMigrationHandler<>(this.context, this.fileVersion, errorHandler);
	}

	private static boolean isDev() {
		Map<String, Object> blackboard = Launch.blackboard;
		return blackboard != null && Boolean.TRUE.equals(blackboard.get("fml.deobfuscatedEnvironment"));
	}

	private void error(ErrorType type, String message) {
		this.errorHandler.handle(type, message);
	}

	// ------------------------------------------------------------------------------------------------
	// Moving and renaming
	// ------------------------------------------------------------------------------------------------

	/**
	 * @return the renamed category, or null if it doesn't exist or the new name is already taken
	 */
	@Nullable
	public IConfigCategory<T> renameCategory(@Nullable IConfigCategory<T> parent, String oldName, String newName) {
		return this.moveCategory(parent, oldName, parent, newName);
	}

	/**
	 * Moves a sub category into another category, keeping its name.
	 *
	 * @return the moved category, or null if it doesn't exist or the name is already taken in the destination
	 */
	@Nullable
	public IConfigCategory<T> moveCategory(@Nullable IConfigCategory<T> src, String name, @Nullable IConfigCategory<T> dst) {
		return this.moveCategory(src, name, dst, name);
	}

	/**
	 * Moves a sub category into another category and renames it.
	 *
	 * @return the moved category, or null if it doesn't exist or the new name is already taken in the destination
	 */
	@Nullable
	public IConfigCategory<T> moveCategory(@Nullable IConfigCategory<T> src, String srcName, @Nullable IConfigCategory<T> dst, String dstName) {
		if (src == null || !src.getSubCategories().containsKey(srcName)) {
			this.error(ErrorType.MISSING, "Can't move category '" + srcName + "' because it doesn't exist");
			return null;
		}
		if (dst == null) {
			this.error(ErrorType.MISSING, "Can't move category '" + srcName + "' because the destination category doesn't exist");
			return null;
		}
		if (src == dst && srcName.equals(dstName)) {
			return src.getSubCategories().get(srcName);
		}
		if (dst.getSubCategories().containsKey(dstName)) {
			this.error(ErrorType.ALREADY_EXISTS, "Can't move category '" + srcName + "' to '" + dstName + "' because a category with that name already exists");
			return null;
		}

		IConfigCategory<T> category = src.getSubCategories().remove(srcName);
		dst.getSubCategories().put(dstName, category);
		return category;
	}

	/**
	 * @return the renamed element, or null if it doesn't exist or the new name is already taken
	 */
	@Nullable
	public IConfigElement<T> renameElement(@Nullable IConfigCategory<T> parent, String oldName, String newName) {
		return this.moveElement(parent, oldName, parent, newName);
	}

	/**
	 * Moves an element into another category, keeping its name.
	 *
	 * @return the moved element, or null if it doesn't exist or the name is already taken in the destination
	 */
	@Nullable
	public IConfigElement<T> moveElement(@Nullable IConfigCategory<T> src, String name, @Nullable IConfigCategory<T> dst) {
		return this.moveElement(src, name, dst, name);
	}

	/**
	 * Moves an element into another category and renames it.
	 *
	 * @return the moved element, or null if it doesn't exist or the new name is already taken in the destination
	 */
	@Nullable
	public IConfigElement<T> moveElement(@Nullable IConfigCategory<T> src, String srcName, @Nullable IConfigCategory<T> dst, String dstName) {
		if (src == null || !src.getElements().containsKey(srcName)) {
			this.error(ErrorType.MISSING, "Can't move element '" + srcName + "' because it doesn't exist");
			return null;
		}
		if (dst == null) {
			this.error(ErrorType.MISSING, "Can't move element '" + srcName + "' because the destination category doesn't exist");
			return null;
		}
		if (src == dst && srcName.equals(dstName)) {
			return src.getElements().get(srcName);
		}
		if (dst.getElements().containsKey(dstName)) {
			this.error(ErrorType.ALREADY_EXISTS, "Can't move element '" + srcName + "' to '" + dstName + "' because an element with that name already exists");
			return null;
		}

		IConfigElement<T> element = src.getElements().remove(srcName);
		dst.getElements().put(dstName, element);
		return element;
	}

	/**
	 * Moves several elements into another category, keeping their names.
	 */
	public void moveElements(@Nullable IConfigCategory<T> src, @Nullable IConfigCategory<T> dst, String... names) {
		for (String name : names) {
			this.moveElement(src, name, dst, name);
		}
	}

	/**
	 * Renames an element or, if there is no element with that name, a sub category.
	 *
	 * @return true if something was renamed
	 */
	public boolean rename(@Nullable IConfigCategory<T> parent, String oldName, String newName) {
		if (parent == null || !parent.getElements().containsKey(oldName) && !parent.getSubCategories().containsKey(oldName)) {
			this.error(ErrorType.MISSING, "Can't rename '" + oldName + "' because neither an element nor a category with that name exists");
			return false;
		}
		if (parent.getElements().containsKey(oldName)) {
			return this.renameElement(parent, oldName, newName) != null;
		}
		return this.renameCategory(parent, oldName, newName) != null;
	}

	/**
	 * Renames sub categories whose names only differ in case from one of the given names to that name, e.g.
	 * {@code "item types"} to {@code "Item Types"}. Forge lowercases the names of all categories, including maps, and
	 * BetterConfig with {@link BetterConfig#lowerCaseCategories()} lowercases the names of categories that aren't maps.
	 * Coming from either, this restores the names the current config expects. Names that already match are skipped.
	 *
	 * @param names correctly cased category names
	 */
	public void restoreCategoryCase(@Nullable IConfigCategory<T> parent, String... names) {
		if (parent == null) {
			this.error(ErrorType.MISSING, "Can't restore the case of categories " + Arrays.toString(names) + " because their parent category doesn't exist");
			return;
		}
		for (String name : names) {
			if (parent.getSubCategories().containsKey(name)) {
				continue;
			}
			String existing = parent.getSubCategories().keySet().stream().filter(name::equalsIgnoreCase).findFirst().orElse(null);
			if (existing == null) {
				this.error(ErrorType.MISSING, "Can't restore the case of category '" + name + "' because no category with that name exists");
				continue;
			}
			this.renameCategory(parent, existing, name);
		}
	}

	// ------------------------------------------------------------------------------------------------
	// Nested categories
	// ------------------------------------------------------------------------------------------------

	/**
	 * @return the category at the given path of sub category names, or null if a category of the path doesn't exist
	 */
	@Nullable
	public IConfigCategory<T> getNestedCategory(@Nullable IConfigCategory<T> category, String... categoryNames) {
		if (category == null) {
			this.error(ErrorType.MISSING, "Can't get category " + Arrays.toString(categoryNames) + " because the start category doesn't exist");
			return null;
		}
		for (String categoryName : categoryNames) {
			category = category.getSubCategories().get(categoryName);
			if (category == null) {
				this.error(ErrorType.MISSING, "Can't get category " + Arrays.toString(categoryNames) + " because category '" + categoryName + "' doesn't exist");
				return null;
			}
		}
		return category;
	}

	/**
	 * @return the category at the given path of sub category names, missing categories of the path are created. Null
	 * if the start category is null
	 */
	@Nullable
	public IConfigCategory<T> getOrCreateNestedCategory(@Nullable IConfigCategory<T> category, String... categoryNames) {
		if (category == null) {
			this.error(ErrorType.MISSING, "Can't create category " + Arrays.toString(categoryNames) + " because the start category doesn't exist");
			return null;
		}
		for (String categoryName : categoryNames) {
			category = category.getSubCategories().computeIfAbsent(categoryName, k -> this.context.createCategory());
		}
		return category;
	}

	// ------------------------------------------------------------------------------------------------
	// Values
	// ------------------------------------------------------------------------------------------------

	public IConfigValue<T> createValue(String value) {
		IConfigValue<T> configValue = this.context.createValue();
		configValue.setValue(value);
		return configValue;
	}

	public IConfigList<T> createList(Iterable<String> values) {
		IConfigList<T> list = this.context.createList();
		for (String value : values) {
			list.getList().add(this.createValue(value));
		}
		return list;
	}

	/**
	 * @return the value of the element, or the fallback if it doesn't exist or isn't a single value
	 */
	public String getValue(@Nullable IConfigCategory<T> category, String name, String fallback) {
		IConfigElement<T> element = category != null ? category.getElements().get(name) : null;
		if (element == null) {
			this.error(ErrorType.MISSING, "Can't get value '" + name + "' because it doesn't exist");
			return fallback;
		}
		if (!(element instanceof IConfigValue)) {
			this.error(ErrorType.WRONG_TYPE, "Can't get value '" + name + "' because it isn't a single value");
			return fallback;
		}
		String value = ((IConfigValue<T>) element).getValue();
		return value != null ? value : fallback;
	}

	/**
	 * @return the values of the list, entries that aren't single values are skipped. Empty if the list is null
	 */
	public List<String> getValues(@Nullable IConfigList<T> list) {
		List<String> values = new ArrayList<>();
		if (list == null) {
			this.error(ErrorType.MISSING, "Can't get the values of a list because it doesn't exist");
			return values;
		}
		for (IConfigElement<T> element : list.getList()) {
			if (!(element instanceof IConfigValue)) {
				this.error(ErrorType.INVALID_ENTRY, "Skipping list entry because it isn't a single value");
				continue;
			}
			String value = ((IConfigValue<T>) element).getValue();
			values.add(value != null ? value : "");
		}
		return values;
	}

	/**
	 * Replaces several single values with one new value. Starting with {@code startValue}, each old value is parsed
	 * and merged into the result, e.g.
	 * {@code mergeValues(category, "Max Level", Integer::parseInt, 0, Math::max, "Old Max A", "Old Max B")}. The old
	 * values are removed. Missing old values are skipped as long as one exists. Values the parser throws on are
	 * {@link ErrorType#INVALID_ENTRY invalid}.
	 *
	 * @param newName may be one of the old names
	 * @return the new value, or null if none of the old values exist or an element with the new name already exists
	 */
	@Nullable
	public <V> IConfigValue<T> mergeValues(@Nullable IConfigCategory<T> category, String newName, Function<String, V> parser, V startValue, BinaryOperator<V> merger, String... oldNames) {
		List<String> presentNames = new ArrayList<>();
		if (category != null) {
			for (String oldName : oldNames) {
				IConfigElement<T> element = category.getElements().get(oldName);
				if (element instanceof IConfigValue) {
					presentNames.add(oldName);
				} else if (element != null) {
					this.error(ErrorType.WRONG_TYPE, "Not merging '" + oldName + "' into '" + newName + "' because it isn't a single value");
				}
			}
		}
		if (presentNames.isEmpty()) {
			this.error(ErrorType.MISSING, "Can't merge " + Arrays.toString(oldNames) + " into '" + newName + "' because none of them exist");
			return null;
		}
		if (!Arrays.asList(oldNames).contains(newName) && category.getElements().containsKey(newName)) {
			this.error(ErrorType.ALREADY_EXISTS, "Can't merge " + Arrays.toString(oldNames) + " into '" + newName + "' because an element with that name already exists");
			return null;
		}

		V result = startValue;
		for (String oldName : presentNames) {
			String value = ((IConfigValue<T>) category.getElements().remove(oldName)).getValue();
			V parsed;
			try {
				parsed = parser.apply(value != null ? value.trim() : "");
			} catch (RuntimeException e) {
				this.error(ErrorType.INVALID_ENTRY, "Skipping value '" + value + "' of '" + oldName + "' while merging it into '" + newName + "' because it can't be parsed");
				continue;
			}
			result = merger.apply(result, parsed);
		}
		IConfigValue<T> merged = this.createValue(String.valueOf(result));
		category.getElements().put(newName, merged);
		return merged;
	}

	/**
	 * Replaces several boolean toggles with one new toggle that is only enabled if all old toggles were enabled.
	 *
	 * @see #mergeValues(IConfigCategory, String, Function, Object, BinaryOperator, String...)
	 */
	@Nullable
	public IConfigValue<T> mergeTogglesAnd(@Nullable IConfigCategory<T> category, String newName, String... oldNames) {
		return this.mergeValues(category, newName, ConfigMigrationHandler::parseBoolean, true, Boolean::logicalAnd, oldNames);
	}

	/**
	 * Replaces several boolean toggles with one new toggle that is enabled if any of the old toggles were enabled.
	 *
	 * @see #mergeValues(IConfigCategory, String, Function, Object, BinaryOperator, String...)
	 */
	@Nullable
	public IConfigValue<T> mergeTogglesOr(@Nullable IConfigCategory<T> category, String newName, String... oldNames) {
		return this.mergeValues(category, newName, ConfigMigrationHandler::parseBoolean, false, Boolean::logicalOr, oldNames);
	}

	private static boolean parseBoolean(String s) {
		if (s.equalsIgnoreCase("true")) {
			return true;
		}
		if (s.equalsIgnoreCase("false")) {
			return false;
		}
		throw new IllegalArgumentException("Not a boolean: " + s);
	}

	// ------------------------------------------------------------------------------------------------
	// Changing types
	// ------------------------------------------------------------------------------------------------

	/**
	 * Turns a single value into a list by splitting it, e.g. {@code "a;b;c"} into the entries {@code a}, {@code b} and
	 * {@code c}. Entries are trimmed, empty entries are skipped. Elements that already are lists are returned unchanged.
	 *
	 * @return the list, or null if the element doesn't exist or isn't a single value or list
	 */
	@Nullable
	public IConfigList<T> splitToList(@Nullable IConfigCategory<T> category, String name, String separator) {
		IConfigElement<T> element = category != null ? category.getElements().get(name) : null;
		if (element == null) {
			this.error(ErrorType.MISSING, "Can't split '" + name + "' into a list because it doesn't exist");
			return null;
		}
		if (element instanceof IConfigList) {
			return (IConfigList<T>) element;
		}
		if (!(element instanceof IConfigValue)) {
			this.error(ErrorType.WRONG_TYPE, "Can't split '" + name + "' into a list because it isn't a single value");
			return null;
		}
		String value = ((IConfigValue<T>) element).getValue();
		List<String> values = new ArrayList<>();
		if (value != null) {
			for (String part : value.split(Pattern.quote(separator))) {
				if (!part.trim().isEmpty()) {
					values.add(part.trim());
				}
			}
		}
		IConfigList<T> list = this.createList(values);
		category.getElements().put(name, list);
		return list;
	}

	/**
	 * Turns a string list with entries like {@code key=value} into a map. Use the value transformer to turn the value
	 * into any {@link IConfigElement} (a list, another map, etc.). Empty entries are skipped, entries without separator
	 * or key are {@link ErrorType#INVALID_ENTRY invalid}.
	 *
	 * @return the map, to be put into {@link IConfigCategory#getSubCategories()}, or null if the list is null
	 */
	@Nullable
	public IConfigCategory<T> transformStringListToMap(@Nullable IConfigList<T> oldList, String separator, Function<String, IConfigElement<T>> valueTransformer) {
		if (oldList == null) {
			this.error(ErrorType.MISSING, "Can't turn a list into a map because it doesn't exist");
			return null;
		}
		IConfigCategory<T> newMap = this.context.createCategory();
		for (String line : this.getValues(oldList)) {
			Map.Entry<String, String> entry = this.splitEntry(line, separator);
			if (entry != null) {
				newMap.getElements().put(entry.getKey(), valueTransformer.apply(entry.getValue()));
			}
		}
		return newMap;
	}

	/**
	 * Turns a string list with entries like {@code key=value} into a map of single values.
	 *
	 * @return the map, to be put into {@link IConfigCategory#getSubCategories()}, or null if the list is null
	 * @see #transformStringListToMap(IConfigList, String, Function)
	 */
	@Nullable
	public IConfigCategory<T> transformStringListToPrimitiveMap(@Nullable IConfigList<T> oldList, String separator) {
		return this.transformStringListToMap(oldList, separator, this::createValue);
	}

	/**
	 * Turns a string list with entries like {@code key=value, value, value} into a map of lists. Entries with the same
	 * key are merged. Values are trimmed, empty values are skipped. Empty entries are skipped, entries without key
	 * separator or key are {@link ErrorType#INVALID_ENTRY invalid}.
	 *
	 * @param keySeparator   separates the key from the values, e.g. {@code "="}
	 * @param valueSeparator separates the values from each other, e.g. {@code ","}
	 * @return the map, to be put into {@link IConfigCategory#getSubCategories()}, or null if the list is null
	 */
	@Nullable
	public IConfigCategory<T> transformStringListToMapOfLists(@Nullable IConfigList<T> oldList, String keySeparator, String valueSeparator) {
		if (oldList == null) {
			this.error(ErrorType.MISSING, "Can't turn a list into a map because it doesn't exist");
			return null;
		}
		Map<String, List<String>> values = new LinkedHashMap<>();
		for (String line : this.getValues(oldList)) {
			Map.Entry<String, String> entry = this.splitEntry(line, keySeparator);
			if (entry == null) {
				continue;
			}
			List<String> keyValues = values.computeIfAbsent(entry.getKey(), k -> new ArrayList<>());
			for (String value : entry.getValue().split(Pattern.quote(valueSeparator))) {
				if (!value.trim().isEmpty()) {
					keyValues.add(value.trim());
				}
			}
		}

		IConfigCategory<T> newMap = this.context.createCategory();
		values.forEach((key, keyValues) -> newMap.getElements().put(key, this.createList(keyValues)));
		return newMap;
	}

	/**
	 * Turns a string list with entries like {@code a; b; c} into a list of objects, with one field per part of the
	 * entry. The last field gets the rest of the entry. Parts are trimmed. Empty entries are skipped, entries with fewer
	 * parts than fields are {@link ErrorType#INVALID_ENTRY invalid}.
	 *
	 * @param fieldNames the names of the fields, in the order of the parts of the entries
	 * @return the new list, or null if the old list is null
	 */
	@Nullable
	public IConfigList<T> transformStringListToObjectList(@Nullable IConfigList<T> oldList, String separator, String... fieldNames) {
		if (oldList == null) {
			this.error(ErrorType.MISSING, "Can't turn a list into a list of objects because it doesn't exist");
			return null;
		}
		IConfigList<T> newList = this.context.createList();
		for (String line : this.getValues(oldList)) {
			if (line.trim().isEmpty()) {
				continue;
			}
			String[] parts = line.split(Pattern.quote(separator), fieldNames.length);
			if (parts.length < fieldNames.length) {
				this.error(ErrorType.INVALID_ENTRY, "Skipping entry '" + line + "' while turning a list into a list of objects because it has fewer than " + fieldNames.length + " parts");
				continue;
			}
			IConfigCategory<T> object = this.context.createCategory();
			for (int i = 0; i < fieldNames.length; i++) {
				object.getElements().put(fieldNames[i], this.createValue(parts[i].trim()));
			}
			// IConfigCategory isn't an IConfigElement in the api, but the implementation is
			newList.getList().add((IConfigElement<T>) (Object) object);
		}
		return newList;
	}

	/**
	 * Replaces a string list with entries like {@code key=value} with a map, which is how a {@code Map<String, ?>}
	 * field is stored.
	 *
	 * @param mapName the name of the map, may be the same as the list name
	 * @return the map, or null if the list doesn't exist, isn't a list or the map already exists
	 * @see #transformStringListToMap(IConfigList, String, Function)
	 */
	@Nullable
	public IConfigCategory<T> listToMap(@Nullable IConfigCategory<T> parent, String listName, String separator, String mapName, Function<String, IConfigElement<T>> valueTransformer) {
		IConfigList<T> list = this.removeListForMap(parent, listName, mapName);
		if (list == null) {
			return null;
		}
		IConfigCategory<T> map = this.transformStringListToMap(list, separator, valueTransformer);
		parent.getSubCategories().put(mapName, map);
		return map;
	}

	/**
	 * Replaces a string list with entries like {@code key=value} with a map of single values, which is how a
	 * {@code Map<String, ?>} field of single values is stored.
	 *
	 * @param mapName the name of the map, may be the same as the list name
	 * @return the map, or null if the list doesn't exist, isn't a list or the map already exists
	 * @see #transformStringListToPrimitiveMap(IConfigList, String)
	 */
	@Nullable
	public IConfigCategory<T> listToPrimitiveMap(@Nullable IConfigCategory<T> parent, String listName, String separator, String mapName) {
		return this.listToMap(parent, listName, separator, mapName, this::createValue);
	}

	/**
	 * Replaces a string list with entries like {@code key=value, value, value} with a map of lists, which is how a
	 * {@code Map<String, List<String>>} field is stored.
	 *
	 * @param mapName the name of the map, may be the same as the list name
	 * @return the map, or null if the list doesn't exist, isn't a list or the map already exists
	 * @see #transformStringListToMapOfLists(IConfigList, String, String)
	 */
	@Nullable
	public IConfigCategory<T> listToMapOfLists(@Nullable IConfigCategory<T> parent, String listName, String keySeparator, String valueSeparator, String mapName) {
		IConfigList<T> list = this.removeListForMap(parent, listName, mapName);
		if (list == null) {
			return null;
		}
		IConfigCategory<T> map = this.transformStringListToMapOfLists(list, keySeparator, valueSeparator);
		parent.getSubCategories().put(mapName, map);
		return map;
	}

	/**
	 * Replaces a string list with entries like {@code a; b; c} with a list of objects.
	 *
	 * @param newName the name of the new list, may be the same as the old one
	 * @return the new list, or null if the old list doesn't exist, isn't a list or an element with the new name already exists
	 * @see #transformStringListToObjectList(IConfigList, String, String...)
	 */
	@Nullable
	public IConfigList<T> listToObjectList(@Nullable IConfigCategory<T> parent, String listName, String separator, String newName, String... fieldNames) {
		IConfigList<T> list = this.getList(parent, listName);
		if (list == null) {
			return null;
		}
		if (!listName.equals(newName) && parent.getElements().containsKey(newName)) {
			this.error(ErrorType.ALREADY_EXISTS, "Can't turn list '" + listName + "' into a list of objects because an element with name '" + newName + "' already exists");
			return null;
		}
		parent.getElements().remove(listName);
		IConfigList<T> newList = this.transformStringListToObjectList(list, separator, fieldNames);
		parent.getElements().put(newName, newList);
		return newList;
	}

	@Nullable
	private IConfigList<T> getList(@Nullable IConfigCategory<T> parent, String listName) {
		IConfigElement<T> element = parent != null ? parent.getElements().get(listName) : null;
		if (element == null) {
			this.error(ErrorType.MISSING, "Can't transform list '" + listName + "' because it doesn't exist");
			return null;
		}
		if (!(element instanceof IConfigList)) {
			this.error(ErrorType.WRONG_TYPE, "Can't transform list '" + listName + "' because it isn't a list");
			return null;
		}
		return (IConfigList<T>) element;
	}

	@Nullable
	private IConfigList<T> removeListForMap(@Nullable IConfigCategory<T> parent, String listName, String mapName) {
		IConfigList<T> list = this.getList(parent, listName);
		if (list == null) {
			return null;
		}
		if (parent.getSubCategories().containsKey(mapName)) {
			this.error(ErrorType.ALREADY_EXISTS, "Can't turn list '" + listName + "' into a map because a category with name '" + mapName + "' already exists");
			return null;
		}
		parent.getElements().remove(listName);
		return list;
	}

	/**
	 * @return the trimmed key and value, or null for empty or invalid entries
	 */
	@Nullable
	private Map.Entry<String, String> splitEntry(String line, String separator) {
		if (line.trim().isEmpty()) {
			return null;
		}
		int split = line.indexOf(separator);
		if (split == -1) {
			this.error(ErrorType.INVALID_ENTRY, "Skipping entry '" + line + "' while turning a list into a map because it doesn't contain '" + separator + "'");
			return null;
		}
		String key = line.substring(0, split).trim();
		if (key.isEmpty()) {
			this.error(ErrorType.INVALID_ENTRY, "Skipping entry '" + line + "' while turning a list into a map because its key is empty");
			return null;
		}
		return new AbstractMap.SimpleImmutableEntry<>(key, line.substring(split + separator.length()).trim());
	}

}
