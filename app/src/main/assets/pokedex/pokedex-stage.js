var __create = Object.create;
var __defProp = Object.defineProperty;
var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
var __getOwnPropNames = Object.getOwnPropertyNames;
var __getProtoOf = Object.getPrototypeOf;
var __hasOwnProp = Object.prototype.hasOwnProperty;
var __esm = (fn, res) => function __init() {
  return fn && (res = (0, fn[__getOwnPropNames(fn)[0]])(fn = 0)), res;
};
var __commonJS = (cb, mod) => function __require() {
  return mod || (0, cb[__getOwnPropNames(cb)[0]])((mod = { exports: {} }).exports, mod), mod.exports;
};
var __export = (target, all) => {
  for (var name in all)
    __defProp(target, name, { get: all[name], enumerable: true });
};
var __copyProps = (to, from, except, desc) => {
  if (from && typeof from === "object" || typeof from === "function") {
    for (let key of __getOwnPropNames(from))
      if (!__hasOwnProp.call(to, key) && key !== except)
        __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
  }
  return to;
};
var __toESM = (mod, isNodeMode, target) => (target = mod != null ? __create(__getProtoOf(mod)) : {}, __copyProps(
  // If the importer is in node compatibility mode or this is not an ESM
  // file that has been converted to a CommonJS file using a Babel-
  // compatible transform (i.e. "__esModule" has not been set), then set
  // "default" to the CommonJS "module.exports" for node compatibility.
  isNodeMode || !mod || !mod.__esModule ? __defProp(target, "default", { value: mod, enumerable: true }) : target,
  mod
));
var __toCommonJS = (mod) => __copyProps(__defProp({}, "__esModule", { value: true }), mod);

// node_modules/base64-js/index.js
var require_base64_js = __commonJS({
  "node_modules/base64-js/index.js"(exports) {
    "use strict";
    init_buffer_global();
    exports.byteLength = byteLength;
    exports.toByteArray = toByteArray;
    exports.fromByteArray = fromByteArray;
    var lookup = [];
    var revLookup = [];
    var Arr = typeof Uint8Array !== "undefined" ? Uint8Array : Array;
    var code = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    for (i = 0, len = code.length; i < len; ++i) {
      lookup[i] = code[i];
      revLookup[code.charCodeAt(i)] = i;
    }
    var i;
    var len;
    revLookup["-".charCodeAt(0)] = 62;
    revLookup["_".charCodeAt(0)] = 63;
    function getLens(b64) {
      var len2 = b64.length;
      if (len2 % 4 > 0) {
        throw new Error("Invalid string. Length must be a multiple of 4");
      }
      var validLen = b64.indexOf("=");
      if (validLen === -1) validLen = len2;
      var placeHoldersLen = validLen === len2 ? 0 : 4 - validLen % 4;
      return [validLen, placeHoldersLen];
    }
    function byteLength(b64) {
      var lens = getLens(b64);
      var validLen = lens[0];
      var placeHoldersLen = lens[1];
      return (validLen + placeHoldersLen) * 3 / 4 - placeHoldersLen;
    }
    function _byteLength(b64, validLen, placeHoldersLen) {
      return (validLen + placeHoldersLen) * 3 / 4 - placeHoldersLen;
    }
    function toByteArray(b64) {
      var tmp;
      var lens = getLens(b64);
      var validLen = lens[0];
      var placeHoldersLen = lens[1];
      var arr = new Arr(_byteLength(b64, validLen, placeHoldersLen));
      var curByte = 0;
      var len2 = placeHoldersLen > 0 ? validLen - 4 : validLen;
      var i2;
      for (i2 = 0; i2 < len2; i2 += 4) {
        tmp = revLookup[b64.charCodeAt(i2)] << 18 | revLookup[b64.charCodeAt(i2 + 1)] << 12 | revLookup[b64.charCodeAt(i2 + 2)] << 6 | revLookup[b64.charCodeAt(i2 + 3)];
        arr[curByte++] = tmp >> 16 & 255;
        arr[curByte++] = tmp >> 8 & 255;
        arr[curByte++] = tmp & 255;
      }
      if (placeHoldersLen === 2) {
        tmp = revLookup[b64.charCodeAt(i2)] << 2 | revLookup[b64.charCodeAt(i2 + 1)] >> 4;
        arr[curByte++] = tmp & 255;
      }
      if (placeHoldersLen === 1) {
        tmp = revLookup[b64.charCodeAt(i2)] << 10 | revLookup[b64.charCodeAt(i2 + 1)] << 4 | revLookup[b64.charCodeAt(i2 + 2)] >> 2;
        arr[curByte++] = tmp >> 8 & 255;
        arr[curByte++] = tmp & 255;
      }
      return arr;
    }
    function tripletToBase64(num) {
      return lookup[num >> 18 & 63] + lookup[num >> 12 & 63] + lookup[num >> 6 & 63] + lookup[num & 63];
    }
    function encodeChunk(uint8, start, end) {
      var tmp;
      var output = [];
      for (var i2 = start; i2 < end; i2 += 3) {
        tmp = (uint8[i2] << 16 & 16711680) + (uint8[i2 + 1] << 8 & 65280) + (uint8[i2 + 2] & 255);
        output.push(tripletToBase64(tmp));
      }
      return output.join("");
    }
    function fromByteArray(uint8) {
      var tmp;
      var len2 = uint8.length;
      var extraBytes = len2 % 3;
      var parts = [];
      var maxChunkLength = 16383;
      for (var i2 = 0, len22 = len2 - extraBytes; i2 < len22; i2 += maxChunkLength) {
        parts.push(encodeChunk(uint8, i2, i2 + maxChunkLength > len22 ? len22 : i2 + maxChunkLength));
      }
      if (extraBytes === 1) {
        tmp = uint8[len2 - 1];
        parts.push(
          lookup[tmp >> 2] + lookup[tmp << 4 & 63] + "=="
        );
      } else if (extraBytes === 2) {
        tmp = (uint8[len2 - 2] << 8) + uint8[len2 - 1];
        parts.push(
          lookup[tmp >> 10] + lookup[tmp >> 4 & 63] + lookup[tmp << 2 & 63] + "="
        );
      }
      return parts.join("");
    }
  }
});

// node_modules/ieee754/index.js
var require_ieee754 = __commonJS({
  "node_modules/ieee754/index.js"(exports) {
    init_buffer_global();
    exports.read = function(buffer, offset, isLE, mLen, nBytes) {
      var e, m;
      var eLen = nBytes * 8 - mLen - 1;
      var eMax = (1 << eLen) - 1;
      var eBias = eMax >> 1;
      var nBits = -7;
      var i = isLE ? nBytes - 1 : 0;
      var d = isLE ? -1 : 1;
      var s = buffer[offset + i];
      i += d;
      e = s & (1 << -nBits) - 1;
      s >>= -nBits;
      nBits += eLen;
      for (; nBits > 0; e = e * 256 + buffer[offset + i], i += d, nBits -= 8) {
      }
      m = e & (1 << -nBits) - 1;
      e >>= -nBits;
      nBits += mLen;
      for (; nBits > 0; m = m * 256 + buffer[offset + i], i += d, nBits -= 8) {
      }
      if (e === 0) {
        e = 1 - eBias;
      } else if (e === eMax) {
        return m ? NaN : (s ? -1 : 1) * Infinity;
      } else {
        m = m + Math.pow(2, mLen);
        e = e - eBias;
      }
      return (s ? -1 : 1) * m * Math.pow(2, e - mLen);
    };
    exports.write = function(buffer, value, offset, isLE, mLen, nBytes) {
      var e, m, c;
      var eLen = nBytes * 8 - mLen - 1;
      var eMax = (1 << eLen) - 1;
      var eBias = eMax >> 1;
      var rt = mLen === 23 ? Math.pow(2, -24) - Math.pow(2, -77) : 0;
      var i = isLE ? 0 : nBytes - 1;
      var d = isLE ? 1 : -1;
      var s = value < 0 || value === 0 && 1 / value < 0 ? 1 : 0;
      value = Math.abs(value);
      if (isNaN(value) || value === Infinity) {
        m = isNaN(value) ? 1 : 0;
        e = eMax;
      } else {
        e = Math.floor(Math.log(value) / Math.LN2);
        if (value * (c = Math.pow(2, -e)) < 1) {
          e--;
          c *= 2;
        }
        if (e + eBias >= 1) {
          value += rt / c;
        } else {
          value += rt * Math.pow(2, 1 - eBias);
        }
        if (value * c >= 2) {
          e++;
          c /= 2;
        }
        if (e + eBias >= eMax) {
          m = 0;
          e = eMax;
        } else if (e + eBias >= 1) {
          m = (value * c - 1) * Math.pow(2, mLen);
          e = e + eBias;
        } else {
          m = value * Math.pow(2, eBias - 1) * Math.pow(2, mLen);
          e = 0;
        }
      }
      for (; mLen >= 8; buffer[offset + i] = m & 255, i += d, m /= 256, mLen -= 8) {
      }
      e = e << mLen | m;
      eLen += mLen;
      for (; eLen > 0; buffer[offset + i] = e & 255, i += d, e /= 256, eLen -= 8) {
      }
      buffer[offset + i - d] |= s * 128;
    };
  }
});

// node_modules/buffer/index.js
var require_buffer = __commonJS({
  "node_modules/buffer/index.js"(exports) {
    "use strict";
    init_buffer_global();
    var base64 = require_base64_js();
    var ieee754 = require_ieee754();
    var customInspectSymbol = typeof Symbol === "function" && typeof Symbol["for"] === "function" ? Symbol["for"]("nodejs.util.inspect.custom") : null;
    exports.Buffer = Buffer5;
    exports.SlowBuffer = SlowBuffer;
    exports.INSPECT_MAX_BYTES = 50;
    var K_MAX_LENGTH = 2147483647;
    exports.kMaxLength = K_MAX_LENGTH;
    Buffer5.TYPED_ARRAY_SUPPORT = typedArraySupport();
    if (!Buffer5.TYPED_ARRAY_SUPPORT && typeof console !== "undefined" && typeof console.error === "function") {
      console.error(
        "This browser lacks typed array (Uint8Array) support which is required by `buffer` v5.x. Use `buffer` v4.x if you require old browser support."
      );
    }
    function typedArraySupport() {
      try {
        const arr = new Uint8Array(1);
        const proto = { foo: function() {
          return 42;
        } };
        Object.setPrototypeOf(proto, Uint8Array.prototype);
        Object.setPrototypeOf(arr, proto);
        return arr.foo() === 42;
      } catch (e) {
        return false;
      }
    }
    Object.defineProperty(Buffer5.prototype, "parent", {
      enumerable: true,
      get: function() {
        if (!Buffer5.isBuffer(this)) return void 0;
        return this.buffer;
      }
    });
    Object.defineProperty(Buffer5.prototype, "offset", {
      enumerable: true,
      get: function() {
        if (!Buffer5.isBuffer(this)) return void 0;
        return this.byteOffset;
      }
    });
    function createBuffer(length) {
      if (length > K_MAX_LENGTH) {
        throw new RangeError('The value "' + length + '" is invalid for option "size"');
      }
      const buf = new Uint8Array(length);
      Object.setPrototypeOf(buf, Buffer5.prototype);
      return buf;
    }
    function Buffer5(arg, encodingOrOffset, length) {
      if (typeof arg === "number") {
        if (typeof encodingOrOffset === "string") {
          throw new TypeError(
            'The "string" argument must be of type string. Received type number'
          );
        }
        return allocUnsafe(arg);
      }
      return from(arg, encodingOrOffset, length);
    }
    Buffer5.poolSize = 8192;
    function from(value, encodingOrOffset, length) {
      if (typeof value === "string") {
        return fromString(value, encodingOrOffset);
      }
      if (ArrayBuffer.isView(value)) {
        return fromArrayView(value);
      }
      if (value == null) {
        throw new TypeError(
          "The first argument must be one of type string, Buffer, ArrayBuffer, Array, or Array-like Object. Received type " + typeof value
        );
      }
      if (isInstance(value, ArrayBuffer) || value && isInstance(value.buffer, ArrayBuffer)) {
        return fromArrayBuffer(value, encodingOrOffset, length);
      }
      if (typeof SharedArrayBuffer !== "undefined" && (isInstance(value, SharedArrayBuffer) || value && isInstance(value.buffer, SharedArrayBuffer))) {
        return fromArrayBuffer(value, encodingOrOffset, length);
      }
      if (typeof value === "number") {
        throw new TypeError(
          'The "value" argument must not be of type number. Received type number'
        );
      }
      const valueOf = value.valueOf && value.valueOf();
      if (valueOf != null && valueOf !== value) {
        return Buffer5.from(valueOf, encodingOrOffset, length);
      }
      const b = fromObject(value);
      if (b) return b;
      if (typeof Symbol !== "undefined" && Symbol.toPrimitive != null && typeof value[Symbol.toPrimitive] === "function") {
        return Buffer5.from(value[Symbol.toPrimitive]("string"), encodingOrOffset, length);
      }
      throw new TypeError(
        "The first argument must be one of type string, Buffer, ArrayBuffer, Array, or Array-like Object. Received type " + typeof value
      );
    }
    Buffer5.from = function(value, encodingOrOffset, length) {
      return from(value, encodingOrOffset, length);
    };
    Object.setPrototypeOf(Buffer5.prototype, Uint8Array.prototype);
    Object.setPrototypeOf(Buffer5, Uint8Array);
    function assertSize(size) {
      if (typeof size !== "number") {
        throw new TypeError('"size" argument must be of type number');
      } else if (size < 0) {
        throw new RangeError('The value "' + size + '" is invalid for option "size"');
      }
    }
    function alloc(size, fill, encoding) {
      assertSize(size);
      if (size <= 0) {
        return createBuffer(size);
      }
      if (fill !== void 0) {
        return typeof encoding === "string" ? createBuffer(size).fill(fill, encoding) : createBuffer(size).fill(fill);
      }
      return createBuffer(size);
    }
    Buffer5.alloc = function(size, fill, encoding) {
      return alloc(size, fill, encoding);
    };
    function allocUnsafe(size) {
      assertSize(size);
      return createBuffer(size < 0 ? 0 : checked(size) | 0);
    }
    Buffer5.allocUnsafe = function(size) {
      return allocUnsafe(size);
    };
    Buffer5.allocUnsafeSlow = function(size) {
      return allocUnsafe(size);
    };
    function fromString(string, encoding) {
      if (typeof encoding !== "string" || encoding === "") {
        encoding = "utf8";
      }
      if (!Buffer5.isEncoding(encoding)) {
        throw new TypeError("Unknown encoding: " + encoding);
      }
      const length = byteLength(string, encoding) | 0;
      let buf = createBuffer(length);
      const actual = buf.write(string, encoding);
      if (actual !== length) {
        buf = buf.slice(0, actual);
      }
      return buf;
    }
    function fromArrayLike(array) {
      const length = array.length < 0 ? 0 : checked(array.length) | 0;
      const buf = createBuffer(length);
      for (let i = 0; i < length; i += 1) {
        buf[i] = array[i] & 255;
      }
      return buf;
    }
    function fromArrayView(arrayView) {
      if (isInstance(arrayView, Uint8Array)) {
        const copy = new Uint8Array(arrayView);
        return fromArrayBuffer(copy.buffer, copy.byteOffset, copy.byteLength);
      }
      return fromArrayLike(arrayView);
    }
    function fromArrayBuffer(array, byteOffset, length) {
      if (byteOffset < 0 || array.byteLength < byteOffset) {
        throw new RangeError('"offset" is outside of buffer bounds');
      }
      if (array.byteLength < byteOffset + (length || 0)) {
        throw new RangeError('"length" is outside of buffer bounds');
      }
      let buf;
      if (byteOffset === void 0 && length === void 0) {
        buf = new Uint8Array(array);
      } else if (length === void 0) {
        buf = new Uint8Array(array, byteOffset);
      } else {
        buf = new Uint8Array(array, byteOffset, length);
      }
      Object.setPrototypeOf(buf, Buffer5.prototype);
      return buf;
    }
    function fromObject(obj) {
      if (Buffer5.isBuffer(obj)) {
        const len = checked(obj.length) | 0;
        const buf = createBuffer(len);
        if (buf.length === 0) {
          return buf;
        }
        obj.copy(buf, 0, 0, len);
        return buf;
      }
      if (obj.length !== void 0) {
        if (typeof obj.length !== "number" || numberIsNaN(obj.length)) {
          return createBuffer(0);
        }
        return fromArrayLike(obj);
      }
      if (obj.type === "Buffer" && Array.isArray(obj.data)) {
        return fromArrayLike(obj.data);
      }
    }
    function checked(length) {
      if (length >= K_MAX_LENGTH) {
        throw new RangeError("Attempt to allocate Buffer larger than maximum size: 0x" + K_MAX_LENGTH.toString(16) + " bytes");
      }
      return length | 0;
    }
    function SlowBuffer(length) {
      if (+length != length) {
        length = 0;
      }
      return Buffer5.alloc(+length);
    }
    Buffer5.isBuffer = function isBuffer(b) {
      return b != null && b._isBuffer === true && b !== Buffer5.prototype;
    };
    Buffer5.compare = function compare(a, b) {
      if (isInstance(a, Uint8Array)) a = Buffer5.from(a, a.offset, a.byteLength);
      if (isInstance(b, Uint8Array)) b = Buffer5.from(b, b.offset, b.byteLength);
      if (!Buffer5.isBuffer(a) || !Buffer5.isBuffer(b)) {
        throw new TypeError(
          'The "buf1", "buf2" arguments must be one of type Buffer or Uint8Array'
        );
      }
      if (a === b) return 0;
      let x = a.length;
      let y = b.length;
      for (let i = 0, len = Math.min(x, y); i < len; ++i) {
        if (a[i] !== b[i]) {
          x = a[i];
          y = b[i];
          break;
        }
      }
      if (x < y) return -1;
      if (y < x) return 1;
      return 0;
    };
    Buffer5.isEncoding = function isEncoding(encoding) {
      switch (String(encoding).toLowerCase()) {
        case "hex":
        case "utf8":
        case "utf-8":
        case "ascii":
        case "latin1":
        case "binary":
        case "base64":
        case "ucs2":
        case "ucs-2":
        case "utf16le":
        case "utf-16le":
          return true;
        default:
          return false;
      }
    };
    Buffer5.concat = function concat(list, length) {
      if (!Array.isArray(list)) {
        throw new TypeError('"list" argument must be an Array of Buffers');
      }
      if (list.length === 0) {
        return Buffer5.alloc(0);
      }
      let i;
      if (length === void 0) {
        length = 0;
        for (i = 0; i < list.length; ++i) {
          length += list[i].length;
        }
      }
      const buffer = Buffer5.allocUnsafe(length);
      let pos = 0;
      for (i = 0; i < list.length; ++i) {
        let buf = list[i];
        if (isInstance(buf, Uint8Array)) {
          if (pos + buf.length > buffer.length) {
            if (!Buffer5.isBuffer(buf)) buf = Buffer5.from(buf);
            buf.copy(buffer, pos);
          } else {
            Uint8Array.prototype.set.call(
              buffer,
              buf,
              pos
            );
          }
        } else if (!Buffer5.isBuffer(buf)) {
          throw new TypeError('"list" argument must be an Array of Buffers');
        } else {
          buf.copy(buffer, pos);
        }
        pos += buf.length;
      }
      return buffer;
    };
    function byteLength(string, encoding) {
      if (Buffer5.isBuffer(string)) {
        return string.length;
      }
      if (ArrayBuffer.isView(string) || isInstance(string, ArrayBuffer)) {
        return string.byteLength;
      }
      if (typeof string !== "string") {
        throw new TypeError(
          'The "string" argument must be one of type string, Buffer, or ArrayBuffer. Received type ' + typeof string
        );
      }
      const len = string.length;
      const mustMatch = arguments.length > 2 && arguments[2] === true;
      if (!mustMatch && len === 0) return 0;
      let loweredCase = false;
      for (; ; ) {
        switch (encoding) {
          case "ascii":
          case "latin1":
          case "binary":
            return len;
          case "utf8":
          case "utf-8":
            return utf8ToBytes(string).length;
          case "ucs2":
          case "ucs-2":
          case "utf16le":
          case "utf-16le":
            return len * 2;
          case "hex":
            return len >>> 1;
          case "base64":
            return base64ToBytes(string).length;
          default:
            if (loweredCase) {
              return mustMatch ? -1 : utf8ToBytes(string).length;
            }
            encoding = ("" + encoding).toLowerCase();
            loweredCase = true;
        }
      }
    }
    Buffer5.byteLength = byteLength;
    function slowToString(encoding, start, end) {
      let loweredCase = false;
      if (start === void 0 || start < 0) {
        start = 0;
      }
      if (start > this.length) {
        return "";
      }
      if (end === void 0 || end > this.length) {
        end = this.length;
      }
      if (end <= 0) {
        return "";
      }
      end >>>= 0;
      start >>>= 0;
      if (end <= start) {
        return "";
      }
      if (!encoding) encoding = "utf8";
      while (true) {
        switch (encoding) {
          case "hex":
            return hexSlice(this, start, end);
          case "utf8":
          case "utf-8":
            return utf8Slice(this, start, end);
          case "ascii":
            return asciiSlice(this, start, end);
          case "latin1":
          case "binary":
            return latin1Slice(this, start, end);
          case "base64":
            return base64Slice(this, start, end);
          case "ucs2":
          case "ucs-2":
          case "utf16le":
          case "utf-16le":
            return utf16leSlice(this, start, end);
          default:
            if (loweredCase) throw new TypeError("Unknown encoding: " + encoding);
            encoding = (encoding + "").toLowerCase();
            loweredCase = true;
        }
      }
    }
    Buffer5.prototype._isBuffer = true;
    function swap(b, n, m) {
      const i = b[n];
      b[n] = b[m];
      b[m] = i;
    }
    Buffer5.prototype.swap16 = function swap16() {
      const len = this.length;
      if (len % 2 !== 0) {
        throw new RangeError("Buffer size must be a multiple of 16-bits");
      }
      for (let i = 0; i < len; i += 2) {
        swap(this, i, i + 1);
      }
      return this;
    };
    Buffer5.prototype.swap32 = function swap32() {
      const len = this.length;
      if (len % 4 !== 0) {
        throw new RangeError("Buffer size must be a multiple of 32-bits");
      }
      for (let i = 0; i < len; i += 4) {
        swap(this, i, i + 3);
        swap(this, i + 1, i + 2);
      }
      return this;
    };
    Buffer5.prototype.swap64 = function swap64() {
      const len = this.length;
      if (len % 8 !== 0) {
        throw new RangeError("Buffer size must be a multiple of 64-bits");
      }
      for (let i = 0; i < len; i += 8) {
        swap(this, i, i + 7);
        swap(this, i + 1, i + 6);
        swap(this, i + 2, i + 5);
        swap(this, i + 3, i + 4);
      }
      return this;
    };
    Buffer5.prototype.toString = function toString2() {
      const length = this.length;
      if (length === 0) return "";
      if (arguments.length === 0) return utf8Slice(this, 0, length);
      return slowToString.apply(this, arguments);
    };
    Buffer5.prototype.toLocaleString = Buffer5.prototype.toString;
    Buffer5.prototype.equals = function equals(b) {
      if (!Buffer5.isBuffer(b)) throw new TypeError("Argument must be a Buffer");
      if (this === b) return true;
      return Buffer5.compare(this, b) === 0;
    };
    Buffer5.prototype.inspect = function inspect() {
      let str = "";
      const max = exports.INSPECT_MAX_BYTES;
      str = this.toString("hex", 0, max).replace(/(.{2})/g, "$1 ").trim();
      if (this.length > max) str += " ... ";
      return "<Buffer " + str + ">";
    };
    if (customInspectSymbol) {
      Buffer5.prototype[customInspectSymbol] = Buffer5.prototype.inspect;
    }
    Buffer5.prototype.compare = function compare(target, start, end, thisStart, thisEnd) {
      if (isInstance(target, Uint8Array)) {
        target = Buffer5.from(target, target.offset, target.byteLength);
      }
      if (!Buffer5.isBuffer(target)) {
        throw new TypeError(
          'The "target" argument must be one of type Buffer or Uint8Array. Received type ' + typeof target
        );
      }
      if (start === void 0) {
        start = 0;
      }
      if (end === void 0) {
        end = target ? target.length : 0;
      }
      if (thisStart === void 0) {
        thisStart = 0;
      }
      if (thisEnd === void 0) {
        thisEnd = this.length;
      }
      if (start < 0 || end > target.length || thisStart < 0 || thisEnd > this.length) {
        throw new RangeError("out of range index");
      }
      if (thisStart >= thisEnd && start >= end) {
        return 0;
      }
      if (thisStart >= thisEnd) {
        return -1;
      }
      if (start >= end) {
        return 1;
      }
      start >>>= 0;
      end >>>= 0;
      thisStart >>>= 0;
      thisEnd >>>= 0;
      if (this === target) return 0;
      let x = thisEnd - thisStart;
      let y = end - start;
      const len = Math.min(x, y);
      const thisCopy = this.slice(thisStart, thisEnd);
      const targetCopy = target.slice(start, end);
      for (let i = 0; i < len; ++i) {
        if (thisCopy[i] !== targetCopy[i]) {
          x = thisCopy[i];
          y = targetCopy[i];
          break;
        }
      }
      if (x < y) return -1;
      if (y < x) return 1;
      return 0;
    };
    function bidirectionalIndexOf(buffer, val, byteOffset, encoding, dir) {
      if (buffer.length === 0) return -1;
      if (typeof byteOffset === "string") {
        encoding = byteOffset;
        byteOffset = 0;
      } else if (byteOffset > 2147483647) {
        byteOffset = 2147483647;
      } else if (byteOffset < -2147483648) {
        byteOffset = -2147483648;
      }
      byteOffset = +byteOffset;
      if (numberIsNaN(byteOffset)) {
        byteOffset = dir ? 0 : buffer.length - 1;
      }
      if (byteOffset < 0) byteOffset = buffer.length + byteOffset;
      if (byteOffset >= buffer.length) {
        if (dir) return -1;
        else byteOffset = buffer.length - 1;
      } else if (byteOffset < 0) {
        if (dir) byteOffset = 0;
        else return -1;
      }
      if (typeof val === "string") {
        val = Buffer5.from(val, encoding);
      }
      if (Buffer5.isBuffer(val)) {
        if (val.length === 0) {
          return -1;
        }
        return arrayIndexOf(buffer, val, byteOffset, encoding, dir);
      } else if (typeof val === "number") {
        val = val & 255;
        if (typeof Uint8Array.prototype.indexOf === "function") {
          if (dir) {
            return Uint8Array.prototype.indexOf.call(buffer, val, byteOffset);
          } else {
            return Uint8Array.prototype.lastIndexOf.call(buffer, val, byteOffset);
          }
        }
        return arrayIndexOf(buffer, [val], byteOffset, encoding, dir);
      }
      throw new TypeError("val must be string, number or Buffer");
    }
    function arrayIndexOf(arr, val, byteOffset, encoding, dir) {
      let indexSize = 1;
      let arrLength = arr.length;
      let valLength = val.length;
      if (encoding !== void 0) {
        encoding = String(encoding).toLowerCase();
        if (encoding === "ucs2" || encoding === "ucs-2" || encoding === "utf16le" || encoding === "utf-16le") {
          if (arr.length < 2 || val.length < 2) {
            return -1;
          }
          indexSize = 2;
          arrLength /= 2;
          valLength /= 2;
          byteOffset /= 2;
        }
      }
      function read(buf, i2) {
        if (indexSize === 1) {
          return buf[i2];
        } else {
          return buf.readUInt16BE(i2 * indexSize);
        }
      }
      let i;
      if (dir) {
        let foundIndex = -1;
        for (i = byteOffset; i < arrLength; i++) {
          if (read(arr, i) === read(val, foundIndex === -1 ? 0 : i - foundIndex)) {
            if (foundIndex === -1) foundIndex = i;
            if (i - foundIndex + 1 === valLength) return foundIndex * indexSize;
          } else {
            if (foundIndex !== -1) i -= i - foundIndex;
            foundIndex = -1;
          }
        }
      } else {
        if (byteOffset + valLength > arrLength) byteOffset = arrLength - valLength;
        for (i = byteOffset; i >= 0; i--) {
          let found = true;
          for (let j = 0; j < valLength; j++) {
            if (read(arr, i + j) !== read(val, j)) {
              found = false;
              break;
            }
          }
          if (found) return i;
        }
      }
      return -1;
    }
    Buffer5.prototype.includes = function includes(val, byteOffset, encoding) {
      return this.indexOf(val, byteOffset, encoding) !== -1;
    };
    Buffer5.prototype.indexOf = function indexOf(val, byteOffset, encoding) {
      return bidirectionalIndexOf(this, val, byteOffset, encoding, true);
    };
    Buffer5.prototype.lastIndexOf = function lastIndexOf(val, byteOffset, encoding) {
      return bidirectionalIndexOf(this, val, byteOffset, encoding, false);
    };
    function hexWrite(buf, string, offset, length) {
      offset = Number(offset) || 0;
      const remaining = buf.length - offset;
      if (!length) {
        length = remaining;
      } else {
        length = Number(length);
        if (length > remaining) {
          length = remaining;
        }
      }
      const strLen = string.length;
      if (length > strLen / 2) {
        length = strLen / 2;
      }
      let i;
      for (i = 0; i < length; ++i) {
        const parsed = parseInt(string.substr(i * 2, 2), 16);
        if (numberIsNaN(parsed)) return i;
        buf[offset + i] = parsed;
      }
      return i;
    }
    function utf8Write(buf, string, offset, length) {
      return blitBuffer(utf8ToBytes(string, buf.length - offset), buf, offset, length);
    }
    function asciiWrite(buf, string, offset, length) {
      return blitBuffer(asciiToBytes(string), buf, offset, length);
    }
    function base64Write(buf, string, offset, length) {
      return blitBuffer(base64ToBytes(string), buf, offset, length);
    }
    function ucs2Write(buf, string, offset, length) {
      return blitBuffer(utf16leToBytes(string, buf.length - offset), buf, offset, length);
    }
    Buffer5.prototype.write = function write(string, offset, length, encoding) {
      if (offset === void 0) {
        encoding = "utf8";
        length = this.length;
        offset = 0;
      } else if (length === void 0 && typeof offset === "string") {
        encoding = offset;
        length = this.length;
        offset = 0;
      } else if (isFinite(offset)) {
        offset = offset >>> 0;
        if (isFinite(length)) {
          length = length >>> 0;
          if (encoding === void 0) encoding = "utf8";
        } else {
          encoding = length;
          length = void 0;
        }
      } else {
        throw new Error(
          "Buffer.write(string, encoding, offset[, length]) is no longer supported"
        );
      }
      const remaining = this.length - offset;
      if (length === void 0 || length > remaining) length = remaining;
      if (string.length > 0 && (length < 0 || offset < 0) || offset > this.length) {
        throw new RangeError("Attempt to write outside buffer bounds");
      }
      if (!encoding) encoding = "utf8";
      let loweredCase = false;
      for (; ; ) {
        switch (encoding) {
          case "hex":
            return hexWrite(this, string, offset, length);
          case "utf8":
          case "utf-8":
            return utf8Write(this, string, offset, length);
          case "ascii":
          case "latin1":
          case "binary":
            return asciiWrite(this, string, offset, length);
          case "base64":
            return base64Write(this, string, offset, length);
          case "ucs2":
          case "ucs-2":
          case "utf16le":
          case "utf-16le":
            return ucs2Write(this, string, offset, length);
          default:
            if (loweredCase) throw new TypeError("Unknown encoding: " + encoding);
            encoding = ("" + encoding).toLowerCase();
            loweredCase = true;
        }
      }
    };
    Buffer5.prototype.toJSON = function toJSON() {
      return {
        type: "Buffer",
        data: Array.prototype.slice.call(this._arr || this, 0)
      };
    };
    function base64Slice(buf, start, end) {
      if (start === 0 && end === buf.length) {
        return base64.fromByteArray(buf);
      } else {
        return base64.fromByteArray(buf.slice(start, end));
      }
    }
    function utf8Slice(buf, start, end) {
      end = Math.min(buf.length, end);
      const res = [];
      let i = start;
      while (i < end) {
        const firstByte = buf[i];
        let codePoint = null;
        let bytesPerSequence = firstByte > 239 ? 4 : firstByte > 223 ? 3 : firstByte > 191 ? 2 : 1;
        if (i + bytesPerSequence <= end) {
          let secondByte, thirdByte, fourthByte, tempCodePoint;
          switch (bytesPerSequence) {
            case 1:
              if (firstByte < 128) {
                codePoint = firstByte;
              }
              break;
            case 2:
              secondByte = buf[i + 1];
              if ((secondByte & 192) === 128) {
                tempCodePoint = (firstByte & 31) << 6 | secondByte & 63;
                if (tempCodePoint > 127) {
                  codePoint = tempCodePoint;
                }
              }
              break;
            case 3:
              secondByte = buf[i + 1];
              thirdByte = buf[i + 2];
              if ((secondByte & 192) === 128 && (thirdByte & 192) === 128) {
                tempCodePoint = (firstByte & 15) << 12 | (secondByte & 63) << 6 | thirdByte & 63;
                if (tempCodePoint > 2047 && (tempCodePoint < 55296 || tempCodePoint > 57343)) {
                  codePoint = tempCodePoint;
                }
              }
              break;
            case 4:
              secondByte = buf[i + 1];
              thirdByte = buf[i + 2];
              fourthByte = buf[i + 3];
              if ((secondByte & 192) === 128 && (thirdByte & 192) === 128 && (fourthByte & 192) === 128) {
                tempCodePoint = (firstByte & 15) << 18 | (secondByte & 63) << 12 | (thirdByte & 63) << 6 | fourthByte & 63;
                if (tempCodePoint > 65535 && tempCodePoint < 1114112) {
                  codePoint = tempCodePoint;
                }
              }
          }
        }
        if (codePoint === null) {
          codePoint = 65533;
          bytesPerSequence = 1;
        } else if (codePoint > 65535) {
          codePoint -= 65536;
          res.push(codePoint >>> 10 & 1023 | 55296);
          codePoint = 56320 | codePoint & 1023;
        }
        res.push(codePoint);
        i += bytesPerSequence;
      }
      return decodeCodePointsArray(res);
    }
    var MAX_ARGUMENTS_LENGTH = 4096;
    function decodeCodePointsArray(codePoints) {
      const len = codePoints.length;
      if (len <= MAX_ARGUMENTS_LENGTH) {
        return String.fromCharCode.apply(String, codePoints);
      }
      let res = "";
      let i = 0;
      while (i < len) {
        res += String.fromCharCode.apply(
          String,
          codePoints.slice(i, i += MAX_ARGUMENTS_LENGTH)
        );
      }
      return res;
    }
    function asciiSlice(buf, start, end) {
      let ret = "";
      end = Math.min(buf.length, end);
      for (let i = start; i < end; ++i) {
        ret += String.fromCharCode(buf[i] & 127);
      }
      return ret;
    }
    function latin1Slice(buf, start, end) {
      let ret = "";
      end = Math.min(buf.length, end);
      for (let i = start; i < end; ++i) {
        ret += String.fromCharCode(buf[i]);
      }
      return ret;
    }
    function hexSlice(buf, start, end) {
      const len = buf.length;
      if (!start || start < 0) start = 0;
      if (!end || end < 0 || end > len) end = len;
      let out = "";
      for (let i = start; i < end; ++i) {
        out += hexSliceLookupTable[buf[i]];
      }
      return out;
    }
    function utf16leSlice(buf, start, end) {
      const bytes = buf.slice(start, end);
      let res = "";
      for (let i = 0; i < bytes.length - 1; i += 2) {
        res += String.fromCharCode(bytes[i] + bytes[i + 1] * 256);
      }
      return res;
    }
    Buffer5.prototype.slice = function slice(start, end) {
      const len = this.length;
      start = ~~start;
      end = end === void 0 ? len : ~~end;
      if (start < 0) {
        start += len;
        if (start < 0) start = 0;
      } else if (start > len) {
        start = len;
      }
      if (end < 0) {
        end += len;
        if (end < 0) end = 0;
      } else if (end > len) {
        end = len;
      }
      if (end < start) end = start;
      const newBuf = this.subarray(start, end);
      Object.setPrototypeOf(newBuf, Buffer5.prototype);
      return newBuf;
    };
    function checkOffset(offset, ext, length) {
      if (offset % 1 !== 0 || offset < 0) throw new RangeError("offset is not uint");
      if (offset + ext > length) throw new RangeError("Trying to access beyond buffer length");
    }
    Buffer5.prototype.readUintLE = Buffer5.prototype.readUIntLE = function readUIntLE(offset, byteLength2, noAssert) {
      offset = offset >>> 0;
      byteLength2 = byteLength2 >>> 0;
      if (!noAssert) checkOffset(offset, byteLength2, this.length);
      let val = this[offset];
      let mul = 1;
      let i = 0;
      while (++i < byteLength2 && (mul *= 256)) {
        val += this[offset + i] * mul;
      }
      return val;
    };
    Buffer5.prototype.readUintBE = Buffer5.prototype.readUIntBE = function readUIntBE(offset, byteLength2, noAssert) {
      offset = offset >>> 0;
      byteLength2 = byteLength2 >>> 0;
      if (!noAssert) {
        checkOffset(offset, byteLength2, this.length);
      }
      let val = this[offset + --byteLength2];
      let mul = 1;
      while (byteLength2 > 0 && (mul *= 256)) {
        val += this[offset + --byteLength2] * mul;
      }
      return val;
    };
    Buffer5.prototype.readUint8 = Buffer5.prototype.readUInt8 = function readUInt8(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 1, this.length);
      return this[offset];
    };
    Buffer5.prototype.readUint16LE = Buffer5.prototype.readUInt16LE = function readUInt16LE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 2, this.length);
      return this[offset] | this[offset + 1] << 8;
    };
    Buffer5.prototype.readUint16BE = Buffer5.prototype.readUInt16BE = function readUInt16BE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 2, this.length);
      return this[offset] << 8 | this[offset + 1];
    };
    Buffer5.prototype.readUint32LE = Buffer5.prototype.readUInt32LE = function readUInt32LE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 4, this.length);
      return (this[offset] | this[offset + 1] << 8 | this[offset + 2] << 16) + this[offset + 3] * 16777216;
    };
    Buffer5.prototype.readUint32BE = Buffer5.prototype.readUInt32BE = function readUInt32BE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 4, this.length);
      return this[offset] * 16777216 + (this[offset + 1] << 16 | this[offset + 2] << 8 | this[offset + 3]);
    };
    Buffer5.prototype.readBigUInt64LE = defineBigIntMethod(function readBigUInt64LE(offset) {
      offset = offset >>> 0;
      validateNumber(offset, "offset");
      const first = this[offset];
      const last = this[offset + 7];
      if (first === void 0 || last === void 0) {
        boundsError(offset, this.length - 8);
      }
      const lo = first + this[++offset] * 2 ** 8 + this[++offset] * 2 ** 16 + this[++offset] * 2 ** 24;
      const hi = this[++offset] + this[++offset] * 2 ** 8 + this[++offset] * 2 ** 16 + last * 2 ** 24;
      return BigInt(lo) + (BigInt(hi) << BigInt(32));
    });
    Buffer5.prototype.readBigUInt64BE = defineBigIntMethod(function readBigUInt64BE(offset) {
      offset = offset >>> 0;
      validateNumber(offset, "offset");
      const first = this[offset];
      const last = this[offset + 7];
      if (first === void 0 || last === void 0) {
        boundsError(offset, this.length - 8);
      }
      const hi = first * 2 ** 24 + this[++offset] * 2 ** 16 + this[++offset] * 2 ** 8 + this[++offset];
      const lo = this[++offset] * 2 ** 24 + this[++offset] * 2 ** 16 + this[++offset] * 2 ** 8 + last;
      return (BigInt(hi) << BigInt(32)) + BigInt(lo);
    });
    Buffer5.prototype.readIntLE = function readIntLE(offset, byteLength2, noAssert) {
      offset = offset >>> 0;
      byteLength2 = byteLength2 >>> 0;
      if (!noAssert) checkOffset(offset, byteLength2, this.length);
      let val = this[offset];
      let mul = 1;
      let i = 0;
      while (++i < byteLength2 && (mul *= 256)) {
        val += this[offset + i] * mul;
      }
      mul *= 128;
      if (val >= mul) val -= Math.pow(2, 8 * byteLength2);
      return val;
    };
    Buffer5.prototype.readIntBE = function readIntBE(offset, byteLength2, noAssert) {
      offset = offset >>> 0;
      byteLength2 = byteLength2 >>> 0;
      if (!noAssert) checkOffset(offset, byteLength2, this.length);
      let i = byteLength2;
      let mul = 1;
      let val = this[offset + --i];
      while (i > 0 && (mul *= 256)) {
        val += this[offset + --i] * mul;
      }
      mul *= 128;
      if (val >= mul) val -= Math.pow(2, 8 * byteLength2);
      return val;
    };
    Buffer5.prototype.readInt8 = function readInt8(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 1, this.length);
      if (!(this[offset] & 128)) return this[offset];
      return (255 - this[offset] + 1) * -1;
    };
    Buffer5.prototype.readInt16LE = function readInt16LE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 2, this.length);
      const val = this[offset] | this[offset + 1] << 8;
      return val & 32768 ? val | 4294901760 : val;
    };
    Buffer5.prototype.readInt16BE = function readInt16BE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 2, this.length);
      const val = this[offset + 1] | this[offset] << 8;
      return val & 32768 ? val | 4294901760 : val;
    };
    Buffer5.prototype.readInt32LE = function readInt32LE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 4, this.length);
      return this[offset] | this[offset + 1] << 8 | this[offset + 2] << 16 | this[offset + 3] << 24;
    };
    Buffer5.prototype.readInt32BE = function readInt32BE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 4, this.length);
      return this[offset] << 24 | this[offset + 1] << 16 | this[offset + 2] << 8 | this[offset + 3];
    };
    Buffer5.prototype.readBigInt64LE = defineBigIntMethod(function readBigInt64LE(offset) {
      offset = offset >>> 0;
      validateNumber(offset, "offset");
      const first = this[offset];
      const last = this[offset + 7];
      if (first === void 0 || last === void 0) {
        boundsError(offset, this.length - 8);
      }
      const val = this[offset + 4] + this[offset + 5] * 2 ** 8 + this[offset + 6] * 2 ** 16 + (last << 24);
      return (BigInt(val) << BigInt(32)) + BigInt(first + this[++offset] * 2 ** 8 + this[++offset] * 2 ** 16 + this[++offset] * 2 ** 24);
    });
    Buffer5.prototype.readBigInt64BE = defineBigIntMethod(function readBigInt64BE(offset) {
      offset = offset >>> 0;
      validateNumber(offset, "offset");
      const first = this[offset];
      const last = this[offset + 7];
      if (first === void 0 || last === void 0) {
        boundsError(offset, this.length - 8);
      }
      const val = (first << 24) + // Overflow
      this[++offset] * 2 ** 16 + this[++offset] * 2 ** 8 + this[++offset];
      return (BigInt(val) << BigInt(32)) + BigInt(this[++offset] * 2 ** 24 + this[++offset] * 2 ** 16 + this[++offset] * 2 ** 8 + last);
    });
    Buffer5.prototype.readFloatLE = function readFloatLE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 4, this.length);
      return ieee754.read(this, offset, true, 23, 4);
    };
    Buffer5.prototype.readFloatBE = function readFloatBE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 4, this.length);
      return ieee754.read(this, offset, false, 23, 4);
    };
    Buffer5.prototype.readDoubleLE = function readDoubleLE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 8, this.length);
      return ieee754.read(this, offset, true, 52, 8);
    };
    Buffer5.prototype.readDoubleBE = function readDoubleBE(offset, noAssert) {
      offset = offset >>> 0;
      if (!noAssert) checkOffset(offset, 8, this.length);
      return ieee754.read(this, offset, false, 52, 8);
    };
    function checkInt(buf, value, offset, ext, max, min) {
      if (!Buffer5.isBuffer(buf)) throw new TypeError('"buffer" argument must be a Buffer instance');
      if (value > max || value < min) throw new RangeError('"value" argument is out of bounds');
      if (offset + ext > buf.length) throw new RangeError("Index out of range");
    }
    Buffer5.prototype.writeUintLE = Buffer5.prototype.writeUIntLE = function writeUIntLE(value, offset, byteLength2, noAssert) {
      value = +value;
      offset = offset >>> 0;
      byteLength2 = byteLength2 >>> 0;
      if (!noAssert) {
        const maxBytes = Math.pow(2, 8 * byteLength2) - 1;
        checkInt(this, value, offset, byteLength2, maxBytes, 0);
      }
      let mul = 1;
      let i = 0;
      this[offset] = value & 255;
      while (++i < byteLength2 && (mul *= 256)) {
        this[offset + i] = value / mul & 255;
      }
      return offset + byteLength2;
    };
    Buffer5.prototype.writeUintBE = Buffer5.prototype.writeUIntBE = function writeUIntBE(value, offset, byteLength2, noAssert) {
      value = +value;
      offset = offset >>> 0;
      byteLength2 = byteLength2 >>> 0;
      if (!noAssert) {
        const maxBytes = Math.pow(2, 8 * byteLength2) - 1;
        checkInt(this, value, offset, byteLength2, maxBytes, 0);
      }
      let i = byteLength2 - 1;
      let mul = 1;
      this[offset + i] = value & 255;
      while (--i >= 0 && (mul *= 256)) {
        this[offset + i] = value / mul & 255;
      }
      return offset + byteLength2;
    };
    Buffer5.prototype.writeUint8 = Buffer5.prototype.writeUInt8 = function writeUInt8(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 1, 255, 0);
      this[offset] = value & 255;
      return offset + 1;
    };
    Buffer5.prototype.writeUint16LE = Buffer5.prototype.writeUInt16LE = function writeUInt16LE(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 2, 65535, 0);
      this[offset] = value & 255;
      this[offset + 1] = value >>> 8;
      return offset + 2;
    };
    Buffer5.prototype.writeUint16BE = Buffer5.prototype.writeUInt16BE = function writeUInt16BE(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 2, 65535, 0);
      this[offset] = value >>> 8;
      this[offset + 1] = value & 255;
      return offset + 2;
    };
    Buffer5.prototype.writeUint32LE = Buffer5.prototype.writeUInt32LE = function writeUInt32LE(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 4, 4294967295, 0);
      this[offset + 3] = value >>> 24;
      this[offset + 2] = value >>> 16;
      this[offset + 1] = value >>> 8;
      this[offset] = value & 255;
      return offset + 4;
    };
    Buffer5.prototype.writeUint32BE = Buffer5.prototype.writeUInt32BE = function writeUInt32BE(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 4, 4294967295, 0);
      this[offset] = value >>> 24;
      this[offset + 1] = value >>> 16;
      this[offset + 2] = value >>> 8;
      this[offset + 3] = value & 255;
      return offset + 4;
    };
    function wrtBigUInt64LE(buf, value, offset, min, max) {
      checkIntBI(value, min, max, buf, offset, 7);
      let lo = Number(value & BigInt(4294967295));
      buf[offset++] = lo;
      lo = lo >> 8;
      buf[offset++] = lo;
      lo = lo >> 8;
      buf[offset++] = lo;
      lo = lo >> 8;
      buf[offset++] = lo;
      let hi = Number(value >> BigInt(32) & BigInt(4294967295));
      buf[offset++] = hi;
      hi = hi >> 8;
      buf[offset++] = hi;
      hi = hi >> 8;
      buf[offset++] = hi;
      hi = hi >> 8;
      buf[offset++] = hi;
      return offset;
    }
    function wrtBigUInt64BE(buf, value, offset, min, max) {
      checkIntBI(value, min, max, buf, offset, 7);
      let lo = Number(value & BigInt(4294967295));
      buf[offset + 7] = lo;
      lo = lo >> 8;
      buf[offset + 6] = lo;
      lo = lo >> 8;
      buf[offset + 5] = lo;
      lo = lo >> 8;
      buf[offset + 4] = lo;
      let hi = Number(value >> BigInt(32) & BigInt(4294967295));
      buf[offset + 3] = hi;
      hi = hi >> 8;
      buf[offset + 2] = hi;
      hi = hi >> 8;
      buf[offset + 1] = hi;
      hi = hi >> 8;
      buf[offset] = hi;
      return offset + 8;
    }
    Buffer5.prototype.writeBigUInt64LE = defineBigIntMethod(function writeBigUInt64LE(value, offset = 0) {
      return wrtBigUInt64LE(this, value, offset, BigInt(0), BigInt("0xffffffffffffffff"));
    });
    Buffer5.prototype.writeBigUInt64BE = defineBigIntMethod(function writeBigUInt64BE(value, offset = 0) {
      return wrtBigUInt64BE(this, value, offset, BigInt(0), BigInt("0xffffffffffffffff"));
    });
    Buffer5.prototype.writeIntLE = function writeIntLE(value, offset, byteLength2, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) {
        const limit = Math.pow(2, 8 * byteLength2 - 1);
        checkInt(this, value, offset, byteLength2, limit - 1, -limit);
      }
      let i = 0;
      let mul = 1;
      let sub = 0;
      this[offset] = value & 255;
      while (++i < byteLength2 && (mul *= 256)) {
        if (value < 0 && sub === 0 && this[offset + i - 1] !== 0) {
          sub = 1;
        }
        this[offset + i] = (value / mul >> 0) - sub & 255;
      }
      return offset + byteLength2;
    };
    Buffer5.prototype.writeIntBE = function writeIntBE(value, offset, byteLength2, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) {
        const limit = Math.pow(2, 8 * byteLength2 - 1);
        checkInt(this, value, offset, byteLength2, limit - 1, -limit);
      }
      let i = byteLength2 - 1;
      let mul = 1;
      let sub = 0;
      this[offset + i] = value & 255;
      while (--i >= 0 && (mul *= 256)) {
        if (value < 0 && sub === 0 && this[offset + i + 1] !== 0) {
          sub = 1;
        }
        this[offset + i] = (value / mul >> 0) - sub & 255;
      }
      return offset + byteLength2;
    };
    Buffer5.prototype.writeInt8 = function writeInt8(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 1, 127, -128);
      if (value < 0) value = 255 + value + 1;
      this[offset] = value & 255;
      return offset + 1;
    };
    Buffer5.prototype.writeInt16LE = function writeInt16LE(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 2, 32767, -32768);
      this[offset] = value & 255;
      this[offset + 1] = value >>> 8;
      return offset + 2;
    };
    Buffer5.prototype.writeInt16BE = function writeInt16BE(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 2, 32767, -32768);
      this[offset] = value >>> 8;
      this[offset + 1] = value & 255;
      return offset + 2;
    };
    Buffer5.prototype.writeInt32LE = function writeInt32LE(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 4, 2147483647, -2147483648);
      this[offset] = value & 255;
      this[offset + 1] = value >>> 8;
      this[offset + 2] = value >>> 16;
      this[offset + 3] = value >>> 24;
      return offset + 4;
    };
    Buffer5.prototype.writeInt32BE = function writeInt32BE(value, offset, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) checkInt(this, value, offset, 4, 2147483647, -2147483648);
      if (value < 0) value = 4294967295 + value + 1;
      this[offset] = value >>> 24;
      this[offset + 1] = value >>> 16;
      this[offset + 2] = value >>> 8;
      this[offset + 3] = value & 255;
      return offset + 4;
    };
    Buffer5.prototype.writeBigInt64LE = defineBigIntMethod(function writeBigInt64LE(value, offset = 0) {
      return wrtBigUInt64LE(this, value, offset, -BigInt("0x8000000000000000"), BigInt("0x7fffffffffffffff"));
    });
    Buffer5.prototype.writeBigInt64BE = defineBigIntMethod(function writeBigInt64BE(value, offset = 0) {
      return wrtBigUInt64BE(this, value, offset, -BigInt("0x8000000000000000"), BigInt("0x7fffffffffffffff"));
    });
    function checkIEEE754(buf, value, offset, ext, max, min) {
      if (offset + ext > buf.length) throw new RangeError("Index out of range");
      if (offset < 0) throw new RangeError("Index out of range");
    }
    function writeFloat(buf, value, offset, littleEndian, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) {
        checkIEEE754(buf, value, offset, 4, 34028234663852886e22, -34028234663852886e22);
      }
      ieee754.write(buf, value, offset, littleEndian, 23, 4);
      return offset + 4;
    }
    Buffer5.prototype.writeFloatLE = function writeFloatLE(value, offset, noAssert) {
      return writeFloat(this, value, offset, true, noAssert);
    };
    Buffer5.prototype.writeFloatBE = function writeFloatBE(value, offset, noAssert) {
      return writeFloat(this, value, offset, false, noAssert);
    };
    function writeDouble(buf, value, offset, littleEndian, noAssert) {
      value = +value;
      offset = offset >>> 0;
      if (!noAssert) {
        checkIEEE754(buf, value, offset, 8, 17976931348623157e292, -17976931348623157e292);
      }
      ieee754.write(buf, value, offset, littleEndian, 52, 8);
      return offset + 8;
    }
    Buffer5.prototype.writeDoubleLE = function writeDoubleLE(value, offset, noAssert) {
      return writeDouble(this, value, offset, true, noAssert);
    };
    Buffer5.prototype.writeDoubleBE = function writeDoubleBE(value, offset, noAssert) {
      return writeDouble(this, value, offset, false, noAssert);
    };
    Buffer5.prototype.copy = function copy(target, targetStart, start, end) {
      if (!Buffer5.isBuffer(target)) throw new TypeError("argument should be a Buffer");
      if (!start) start = 0;
      if (!end && end !== 0) end = this.length;
      if (targetStart >= target.length) targetStart = target.length;
      if (!targetStart) targetStart = 0;
      if (end > 0 && end < start) end = start;
      if (end === start) return 0;
      if (target.length === 0 || this.length === 0) return 0;
      if (targetStart < 0) {
        throw new RangeError("targetStart out of bounds");
      }
      if (start < 0 || start >= this.length) throw new RangeError("Index out of range");
      if (end < 0) throw new RangeError("sourceEnd out of bounds");
      if (end > this.length) end = this.length;
      if (target.length - targetStart < end - start) {
        end = target.length - targetStart + start;
      }
      const len = end - start;
      if (this === target && typeof Uint8Array.prototype.copyWithin === "function") {
        this.copyWithin(targetStart, start, end);
      } else {
        Uint8Array.prototype.set.call(
          target,
          this.subarray(start, end),
          targetStart
        );
      }
      return len;
    };
    Buffer5.prototype.fill = function fill(val, start, end, encoding) {
      if (typeof val === "string") {
        if (typeof start === "string") {
          encoding = start;
          start = 0;
          end = this.length;
        } else if (typeof end === "string") {
          encoding = end;
          end = this.length;
        }
        if (encoding !== void 0 && typeof encoding !== "string") {
          throw new TypeError("encoding must be a string");
        }
        if (typeof encoding === "string" && !Buffer5.isEncoding(encoding)) {
          throw new TypeError("Unknown encoding: " + encoding);
        }
        if (val.length === 1) {
          const code = val.charCodeAt(0);
          if (encoding === "utf8" && code < 128 || encoding === "latin1") {
            val = code;
          }
        }
      } else if (typeof val === "number") {
        val = val & 255;
      } else if (typeof val === "boolean") {
        val = Number(val);
      }
      if (start < 0 || this.length < start || this.length < end) {
        throw new RangeError("Out of range index");
      }
      if (end <= start) {
        return this;
      }
      start = start >>> 0;
      end = end === void 0 ? this.length : end >>> 0;
      if (!val) val = 0;
      let i;
      if (typeof val === "number") {
        for (i = start; i < end; ++i) {
          this[i] = val;
        }
      } else {
        const bytes = Buffer5.isBuffer(val) ? val : Buffer5.from(val, encoding);
        const len = bytes.length;
        if (len === 0) {
          throw new TypeError('The value "' + val + '" is invalid for argument "value"');
        }
        for (i = 0; i < end - start; ++i) {
          this[i + start] = bytes[i % len];
        }
      }
      return this;
    };
    var errors = {};
    function E(sym, getMessage, Base) {
      errors[sym] = class NodeError extends Base {
        constructor() {
          super();
          Object.defineProperty(this, "message", {
            value: getMessage.apply(this, arguments),
            writable: true,
            configurable: true
          });
          this.name = `${this.name} [${sym}]`;
          this.stack;
          delete this.name;
        }
        get code() {
          return sym;
        }
        set code(value) {
          Object.defineProperty(this, "code", {
            configurable: true,
            enumerable: true,
            value,
            writable: true
          });
        }
        toString() {
          return `${this.name} [${sym}]: ${this.message}`;
        }
      };
    }
    E(
      "ERR_BUFFER_OUT_OF_BOUNDS",
      function(name) {
        if (name) {
          return `${name} is outside of buffer bounds`;
        }
        return "Attempt to access memory outside buffer bounds";
      },
      RangeError
    );
    E(
      "ERR_INVALID_ARG_TYPE",
      function(name, actual) {
        return `The "${name}" argument must be of type number. Received type ${typeof actual}`;
      },
      TypeError
    );
    E(
      "ERR_OUT_OF_RANGE",
      function(str, range, input) {
        let msg = `The value of "${str}" is out of range.`;
        let received = input;
        if (Number.isInteger(input) && Math.abs(input) > 2 ** 32) {
          received = addNumericalSeparator(String(input));
        } else if (typeof input === "bigint") {
          received = String(input);
          if (input > BigInt(2) ** BigInt(32) || input < -(BigInt(2) ** BigInt(32))) {
            received = addNumericalSeparator(received);
          }
          received += "n";
        }
        msg += ` It must be ${range}. Received ${received}`;
        return msg;
      },
      RangeError
    );
    function addNumericalSeparator(val) {
      let res = "";
      let i = val.length;
      const start = val[0] === "-" ? 1 : 0;
      for (; i >= start + 4; i -= 3) {
        res = `_${val.slice(i - 3, i)}${res}`;
      }
      return `${val.slice(0, i)}${res}`;
    }
    function checkBounds(buf, offset, byteLength2) {
      validateNumber(offset, "offset");
      if (buf[offset] === void 0 || buf[offset + byteLength2] === void 0) {
        boundsError(offset, buf.length - (byteLength2 + 1));
      }
    }
    function checkIntBI(value, min, max, buf, offset, byteLength2) {
      if (value > max || value < min) {
        const n = typeof min === "bigint" ? "n" : "";
        let range;
        if (byteLength2 > 3) {
          if (min === 0 || min === BigInt(0)) {
            range = `>= 0${n} and < 2${n} ** ${(byteLength2 + 1) * 8}${n}`;
          } else {
            range = `>= -(2${n} ** ${(byteLength2 + 1) * 8 - 1}${n}) and < 2 ** ${(byteLength2 + 1) * 8 - 1}${n}`;
          }
        } else {
          range = `>= ${min}${n} and <= ${max}${n}`;
        }
        throw new errors.ERR_OUT_OF_RANGE("value", range, value);
      }
      checkBounds(buf, offset, byteLength2);
    }
    function validateNumber(value, name) {
      if (typeof value !== "number") {
        throw new errors.ERR_INVALID_ARG_TYPE(name, "number", value);
      }
    }
    function boundsError(value, length, type) {
      if (Math.floor(value) !== value) {
        validateNumber(value, type);
        throw new errors.ERR_OUT_OF_RANGE(type || "offset", "an integer", value);
      }
      if (length < 0) {
        throw new errors.ERR_BUFFER_OUT_OF_BOUNDS();
      }
      throw new errors.ERR_OUT_OF_RANGE(
        type || "offset",
        `>= ${type ? 1 : 0} and <= ${length}`,
        value
      );
    }
    var INVALID_BASE64_RE = /[^+/0-9A-Za-z-_]/g;
    function base64clean(str) {
      str = str.split("=")[0];
      str = str.trim().replace(INVALID_BASE64_RE, "");
      if (str.length < 2) return "";
      while (str.length % 4 !== 0) {
        str = str + "=";
      }
      return str;
    }
    function utf8ToBytes(string, units) {
      units = units || Infinity;
      let codePoint;
      const length = string.length;
      let leadSurrogate = null;
      const bytes = [];
      for (let i = 0; i < length; ++i) {
        codePoint = string.charCodeAt(i);
        if (codePoint > 55295 && codePoint < 57344) {
          if (!leadSurrogate) {
            if (codePoint > 56319) {
              if ((units -= 3) > -1) bytes.push(239, 191, 189);
              continue;
            } else if (i + 1 === length) {
              if ((units -= 3) > -1) bytes.push(239, 191, 189);
              continue;
            }
            leadSurrogate = codePoint;
            continue;
          }
          if (codePoint < 56320) {
            if ((units -= 3) > -1) bytes.push(239, 191, 189);
            leadSurrogate = codePoint;
            continue;
          }
          codePoint = (leadSurrogate - 55296 << 10 | codePoint - 56320) + 65536;
        } else if (leadSurrogate) {
          if ((units -= 3) > -1) bytes.push(239, 191, 189);
        }
        leadSurrogate = null;
        if (codePoint < 128) {
          if ((units -= 1) < 0) break;
          bytes.push(codePoint);
        } else if (codePoint < 2048) {
          if ((units -= 2) < 0) break;
          bytes.push(
            codePoint >> 6 | 192,
            codePoint & 63 | 128
          );
        } else if (codePoint < 65536) {
          if ((units -= 3) < 0) break;
          bytes.push(
            codePoint >> 12 | 224,
            codePoint >> 6 & 63 | 128,
            codePoint & 63 | 128
          );
        } else if (codePoint < 1114112) {
          if ((units -= 4) < 0) break;
          bytes.push(
            codePoint >> 18 | 240,
            codePoint >> 12 & 63 | 128,
            codePoint >> 6 & 63 | 128,
            codePoint & 63 | 128
          );
        } else {
          throw new Error("Invalid code point");
        }
      }
      return bytes;
    }
    function asciiToBytes(str) {
      const byteArray = [];
      for (let i = 0; i < str.length; ++i) {
        byteArray.push(str.charCodeAt(i) & 255);
      }
      return byteArray;
    }
    function utf16leToBytes(str, units) {
      let c, hi, lo;
      const byteArray = [];
      for (let i = 0; i < str.length; ++i) {
        if ((units -= 2) < 0) break;
        c = str.charCodeAt(i);
        hi = c >> 8;
        lo = c % 256;
        byteArray.push(lo);
        byteArray.push(hi);
      }
      return byteArray;
    }
    function base64ToBytes(str) {
      return base64.toByteArray(base64clean(str));
    }
    function blitBuffer(src, dst, offset, length) {
      let i;
      for (i = 0; i < length; ++i) {
        if (i + offset >= dst.length || i >= src.length) break;
        dst[i + offset] = src[i];
      }
      return i;
    }
    function isInstance(obj, type) {
      return obj instanceof type || obj != null && obj.constructor != null && obj.constructor.name != null && obj.constructor.name === type.name;
    }
    function numberIsNaN(obj) {
      return obj !== obj;
    }
    var hexSliceLookupTable = function() {
      const alphabet = "0123456789abcdef";
      const table = new Array(256);
      for (let i = 0; i < 16; ++i) {
        const i16 = i * 16;
        for (let j = 0; j < 16; ++j) {
          table[i16 + j] = alphabet[i] + alphabet[j];
        }
      }
      return table;
    }();
    function defineBigIntMethod(fn) {
      return typeof BigInt === "undefined" ? BufferBigIntNotDefined : fn;
    }
    function BufferBigIntNotDefined() {
      throw new Error("BigInt not supported");
    }
  }
});

// host/buffer-global.js
var import_buffer;
var init_buffer_global = __esm({
  "host/buffer-global.js"() {
    import_buffer = __toESM(require_buffer(), 1);
  }
});

// node_modules/pako/dist/pako.esm.mjs
function zero$1(buf) {
  let len = buf.length;
  while (--len >= 0) {
    buf[len] = 0;
  }
}
function StaticTreeDesc(static_tree, extra_bits, extra_base, elems, max_length) {
  this.static_tree = static_tree;
  this.extra_bits = extra_bits;
  this.extra_base = extra_base;
  this.elems = elems;
  this.max_length = max_length;
  this.has_stree = static_tree && static_tree.length;
}
function TreeDesc(dyn_tree, stat_desc) {
  this.dyn_tree = dyn_tree;
  this.max_code = 0;
  this.stat_desc = stat_desc;
}
function Config(good_length, max_lazy, nice_length, max_chain, func) {
  this.good_length = good_length;
  this.max_lazy = max_lazy;
  this.nice_length = nice_length;
  this.max_chain = max_chain;
  this.func = func;
}
function DeflateState() {
  this.strm = null;
  this.status = 0;
  this.pending_buf = null;
  this.pending_buf_size = 0;
  this.pending_out = 0;
  this.pending = 0;
  this.wrap = 0;
  this.gzhead = null;
  this.gzindex = 0;
  this.method = Z_DEFLATED$2;
  this.last_flush = -1;
  this.w_size = 0;
  this.w_bits = 0;
  this.w_mask = 0;
  this.window = null;
  this.window_size = 0;
  this.prev = null;
  this.head = null;
  this.ins_h = 0;
  this.hash_size = 0;
  this.hash_bits = 0;
  this.hash_mask = 0;
  this.hash_shift = 0;
  this.block_start = 0;
  this.match_length = 0;
  this.prev_match = 0;
  this.match_available = 0;
  this.strstart = 0;
  this.match_start = 0;
  this.lookahead = 0;
  this.prev_length = 0;
  this.max_chain_length = 0;
  this.max_lazy_match = 0;
  this.level = 0;
  this.strategy = 0;
  this.good_match = 0;
  this.nice_match = 0;
  this.dyn_ltree = new Uint16Array(HEAP_SIZE * 2);
  this.dyn_dtree = new Uint16Array((2 * D_CODES + 1) * 2);
  this.bl_tree = new Uint16Array((2 * BL_CODES + 1) * 2);
  zero(this.dyn_ltree);
  zero(this.dyn_dtree);
  zero(this.bl_tree);
  this.l_desc = null;
  this.d_desc = null;
  this.bl_desc = null;
  this.bl_count = new Uint16Array(MAX_BITS + 1);
  this.heap = new Uint16Array(2 * L_CODES + 1);
  zero(this.heap);
  this.heap_len = 0;
  this.heap_max = 0;
  this.depth = new Uint16Array(2 * L_CODES + 1);
  zero(this.depth);
  this.sym_buf = 0;
  this.lit_bufsize = 0;
  this.sym_next = 0;
  this.sym_end = 0;
  this.opt_len = 0;
  this.static_len = 0;
  this.matches = 0;
  this.insert = 0;
  this.bi_buf = 0;
  this.bi_valid = 0;
}
function ZStream() {
  this.input = null;
  this.next_in = 0;
  this.avail_in = 0;
  this.total_in = 0;
  this.output = null;
  this.next_out = 0;
  this.avail_out = 0;
  this.total_out = 0;
  this.msg = "";
  this.state = null;
  this.data_type = 2;
  this.adler = 0;
}
function Deflate$1(options) {
  this.options = common.assign({
    level: Z_DEFAULT_COMPRESSION,
    method: Z_DEFLATED$1,
    chunkSize: 16384,
    windowBits: 15,
    memLevel: 8,
    strategy: Z_DEFAULT_STRATEGY
  }, options || {});
  let opt = this.options;
  if (opt.raw && opt.windowBits > 0) {
    opt.windowBits = -opt.windowBits;
  } else if (opt.gzip && opt.windowBits > 0 && opt.windowBits < 16) {
    opt.windowBits += 16;
  }
  this.err = 0;
  this.msg = "";
  this.ended = false;
  this.chunks = [];
  this.strm = new zstream();
  this.strm.avail_out = 0;
  let status = deflate_1$2.deflateInit2(
    this.strm,
    opt.level,
    opt.method,
    opt.windowBits,
    opt.memLevel,
    opt.strategy
  );
  if (status !== Z_OK$2) {
    throw new Error(messages[status]);
  }
  if (opt.header) {
    deflate_1$2.deflateSetHeader(this.strm, opt.header);
  }
  if (opt.dictionary) {
    let dict;
    if (typeof opt.dictionary === "string") {
      dict = strings.string2buf(opt.dictionary);
    } else if (toString$1.call(opt.dictionary) === "[object ArrayBuffer]") {
      dict = new Uint8Array(opt.dictionary);
    } else {
      dict = opt.dictionary;
    }
    status = deflate_1$2.deflateSetDictionary(this.strm, dict);
    if (status !== Z_OK$2) {
      throw new Error(messages[status]);
    }
    this._dict_set = true;
  }
}
function deflate$1(input, options) {
  const deflator = new Deflate$1(options);
  deflator.push(input, true);
  if (deflator.err) {
    throw deflator.msg || messages[deflator.err];
  }
  return deflator.result;
}
function deflateRaw$1(input, options) {
  options = options || {};
  options.raw = true;
  return deflate$1(input, options);
}
function gzip$1(input, options) {
  options = options || {};
  options.gzip = true;
  return deflate$1(input, options);
}
function InflateState() {
  this.strm = null;
  this.mode = 0;
  this.last = false;
  this.wrap = 0;
  this.havedict = false;
  this.flags = 0;
  this.dmax = 0;
  this.check = 0;
  this.total = 0;
  this.head = null;
  this.wbits = 0;
  this.wsize = 0;
  this.whave = 0;
  this.wnext = 0;
  this.window = null;
  this.hold = 0;
  this.bits = 0;
  this.length = 0;
  this.offset = 0;
  this.extra = 0;
  this.lencode = null;
  this.distcode = null;
  this.lenbits = 0;
  this.distbits = 0;
  this.ncode = 0;
  this.nlen = 0;
  this.ndist = 0;
  this.have = 0;
  this.next = null;
  this.lens = new Uint16Array(320);
  this.work = new Uint16Array(288);
  this.lendyn = null;
  this.distdyn = null;
  this.sane = 0;
  this.back = 0;
  this.was = 0;
}
function GZheader() {
  this.text = 0;
  this.time = 0;
  this.xflags = 0;
  this.os = 0;
  this.extra = null;
  this.extra_len = 0;
  this.name = "";
  this.comment = "";
  this.hcrc = 0;
  this.done = false;
}
function Inflate$1(options) {
  this.options = common.assign({
    chunkSize: 1024 * 64,
    windowBits: 15,
    to: ""
  }, options || {});
  const opt = this.options;
  if (opt.raw && opt.windowBits >= 0 && opt.windowBits < 16) {
    opt.windowBits = -opt.windowBits;
    if (opt.windowBits === 0) {
      opt.windowBits = -15;
    }
  }
  if (opt.windowBits >= 0 && opt.windowBits < 16 && !(options && options.windowBits)) {
    opt.windowBits += 32;
  }
  if (opt.windowBits > 15 && opt.windowBits < 48) {
    if ((opt.windowBits & 15) === 0) {
      opt.windowBits |= 15;
    }
  }
  this.err = 0;
  this.msg = "";
  this.ended = false;
  this.chunks = [];
  this.strm = new zstream();
  this.strm.avail_out = 0;
  let status = inflate_1$2.inflateInit2(
    this.strm,
    opt.windowBits
  );
  if (status !== Z_OK) {
    throw new Error(messages[status]);
  }
  this.header = new gzheader();
  inflate_1$2.inflateGetHeader(this.strm, this.header);
  if (opt.dictionary) {
    if (typeof opt.dictionary === "string") {
      opt.dictionary = strings.string2buf(opt.dictionary);
    } else if (toString.call(opt.dictionary) === "[object ArrayBuffer]") {
      opt.dictionary = new Uint8Array(opt.dictionary);
    }
    if (opt.raw) {
      status = inflate_1$2.inflateSetDictionary(this.strm, opt.dictionary);
      if (status !== Z_OK) {
        throw new Error(messages[status]);
      }
    }
  }
}
function inflate$1(input, options) {
  const inflator = new Inflate$1(options);
  inflator.push(input);
  if (inflator.err) throw inflator.msg || messages[inflator.err];
  return inflator.result;
}
function inflateRaw$1(input, options) {
  options = options || {};
  options.raw = true;
  return inflate$1(input, options);
}
var Z_FIXED$1, Z_BINARY, Z_TEXT, Z_UNKNOWN$1, STORED_BLOCK, STATIC_TREES, DYN_TREES, MIN_MATCH$1, MAX_MATCH$1, LENGTH_CODES$1, LITERALS$1, L_CODES$1, D_CODES$1, BL_CODES$1, HEAP_SIZE$1, MAX_BITS$1, Buf_size, MAX_BL_BITS, END_BLOCK, REP_3_6, REPZ_3_10, REPZ_11_138, extra_lbits, extra_dbits, extra_blbits, bl_order, DIST_CODE_LEN, static_ltree, static_dtree, _dist_code, _length_code, base_length, base_dist, static_l_desc, static_d_desc, static_bl_desc, d_code, put_short, send_bits, send_code, bi_reverse, bi_flush, gen_bitlen, gen_codes, tr_static_init, init_block, bi_windup, smaller, pqdownheap, compress_block, build_tree, scan_tree, send_tree, build_bl_tree, send_all_trees, detect_data_type, static_init_done, _tr_init$1, _tr_stored_block$1, _tr_align$1, _tr_flush_block$1, _tr_tally$1, _tr_init_1, _tr_stored_block_1, _tr_flush_block_1, _tr_tally_1, _tr_align_1, trees, adler32, adler32_1, makeTable, crcTable, crc32, crc32_1, messages, constants$2, _tr_init, _tr_stored_block, _tr_flush_block, _tr_tally, _tr_align, Z_NO_FLUSH$2, Z_PARTIAL_FLUSH, Z_FULL_FLUSH$1, Z_FINISH$3, Z_BLOCK$1, Z_OK$3, Z_STREAM_END$3, Z_STREAM_ERROR$2, Z_DATA_ERROR$2, Z_BUF_ERROR$1, Z_DEFAULT_COMPRESSION$1, Z_FILTERED, Z_HUFFMAN_ONLY, Z_RLE, Z_FIXED, Z_DEFAULT_STRATEGY$1, Z_UNKNOWN, Z_DEFLATED$2, MAX_MEM_LEVEL, MAX_WBITS$1, DEF_MEM_LEVEL, LENGTH_CODES, LITERALS, L_CODES, D_CODES, BL_CODES, HEAP_SIZE, MAX_BITS, MIN_MATCH, MAX_MATCH, MIN_LOOKAHEAD, PRESET_DICT, INIT_STATE, GZIP_STATE, EXTRA_STATE, NAME_STATE, COMMENT_STATE, HCRC_STATE, BUSY_STATE, FINISH_STATE, BS_NEED_MORE, BS_BLOCK_DONE, BS_FINISH_STARTED, BS_FINISH_DONE, OS_CODE, err, rank, zero, slide_hash, HASH_ZLIB, HASH, flush_pending, flush_block_only, put_byte, putShortMSB, read_buf, longest_match, fill_window, deflate_stored, deflate_fast, deflate_slow, deflate_rle, deflate_huff, configuration_table, lm_init, deflateStateCheck, deflateResetKeep, deflateReset, deflateSetHeader, deflateInit2, deflateInit, deflate$2, deflateEnd, deflateSetDictionary, deflateInit_1, deflateInit2_1, deflateReset_1, deflateResetKeep_1, deflateSetHeader_1, deflate_2$1, deflateEnd_1, deflateSetDictionary_1, deflateInfo, deflate_1$2, _has, assign, flattenChunks, common, STR_APPLY_UIA_OK, _utf8len, string2buf, buf2binstring, buf2string, utf8border, strings, zstream, toString$1, Z_NO_FLUSH$1, Z_SYNC_FLUSH, Z_FULL_FLUSH, Z_FINISH$2, Z_OK$2, Z_STREAM_END$2, Z_DEFAULT_COMPRESSION, Z_DEFAULT_STRATEGY, Z_DEFLATED$1, Deflate_1$1, deflate_2, deflateRaw_1$1, gzip_1$1, constants$1, deflate_1$1, BAD$1, TYPE$1, inffast, MAXBITS, ENOUGH_LENS$1, ENOUGH_DISTS$1, CODES$1, LENS$1, DISTS$1, lbase, lext, dbase, dext, inflate_table, inftrees, CODES, LENS, DISTS, Z_FINISH$1, Z_BLOCK, Z_TREES, Z_OK$1, Z_STREAM_END$1, Z_NEED_DICT$1, Z_STREAM_ERROR$1, Z_DATA_ERROR$1, Z_MEM_ERROR$1, Z_BUF_ERROR, Z_DEFLATED, HEAD, FLAGS, TIME, OS, EXLEN, EXTRA, NAME, COMMENT, HCRC, DICTID, DICT, TYPE, TYPEDO, STORED, COPY_, COPY, TABLE, LENLENS, CODELENS, LEN_, LEN, LENEXT, DIST, DISTEXT, MATCH, LIT, CHECK, LENGTH, DONE, BAD, MEM, SYNC, ENOUGH_LENS, ENOUGH_DISTS, MAX_WBITS, DEF_WBITS, zswap32, inflateStateCheck, inflateResetKeep, inflateReset, inflateReset2, inflateInit2, inflateInit, virgin, lenfix, distfix, fixedtables, updatewindow, inflate$2, inflateEnd, inflateGetHeader, inflateSetDictionary, inflateReset_1, inflateReset2_1, inflateResetKeep_1, inflateInit_1, inflateInit2_1, inflate_2$1, inflateEnd_1, inflateGetHeader_1, inflateSetDictionary_1, inflateInfo, inflate_1$2, gzheader, toString, Z_NO_FLUSH, Z_FINISH, Z_OK, Z_STREAM_END, Z_NEED_DICT, Z_STREAM_ERROR, Z_DATA_ERROR, Z_MEM_ERROR, Inflate_1$1, inflate_2, inflateRaw_1$1, ungzip$1, constants, inflate_1$1, Deflate, deflate, deflateRaw, gzip, Inflate, inflate, inflateRaw, ungzip, deflate_1, inflate_1;
var init_pako_esm = __esm({
  "node_modules/pako/dist/pako.esm.mjs"() {
    init_buffer_global();
    Z_FIXED$1 = 4;
    Z_BINARY = 0;
    Z_TEXT = 1;
    Z_UNKNOWN$1 = 2;
    STORED_BLOCK = 0;
    STATIC_TREES = 1;
    DYN_TREES = 2;
    MIN_MATCH$1 = 3;
    MAX_MATCH$1 = 258;
    LENGTH_CODES$1 = 29;
    LITERALS$1 = 256;
    L_CODES$1 = LITERALS$1 + 1 + LENGTH_CODES$1;
    D_CODES$1 = 30;
    BL_CODES$1 = 19;
    HEAP_SIZE$1 = 2 * L_CODES$1 + 1;
    MAX_BITS$1 = 15;
    Buf_size = 16;
    MAX_BL_BITS = 7;
    END_BLOCK = 256;
    REP_3_6 = 16;
    REPZ_3_10 = 17;
    REPZ_11_138 = 18;
    extra_lbits = /* extra bits for each length code */
    new Uint8Array([0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0]);
    extra_dbits = /* extra bits for each distance code */
    new Uint8Array([0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13]);
    extra_blbits = /* extra bits for each bit length code */
    new Uint8Array([0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2, 3, 7]);
    bl_order = new Uint8Array([16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15]);
    DIST_CODE_LEN = 512;
    static_ltree = new Array((L_CODES$1 + 2) * 2);
    zero$1(static_ltree);
    static_dtree = new Array(D_CODES$1 * 2);
    zero$1(static_dtree);
    _dist_code = new Array(DIST_CODE_LEN);
    zero$1(_dist_code);
    _length_code = new Array(MAX_MATCH$1 - MIN_MATCH$1 + 1);
    zero$1(_length_code);
    base_length = new Array(LENGTH_CODES$1);
    zero$1(base_length);
    base_dist = new Array(D_CODES$1);
    zero$1(base_dist);
    d_code = (dist) => {
      return dist < 256 ? _dist_code[dist] : _dist_code[256 + (dist >>> 7)];
    };
    put_short = (s, w) => {
      s.pending_buf[s.pending++] = w & 255;
      s.pending_buf[s.pending++] = w >>> 8 & 255;
    };
    send_bits = (s, value, length) => {
      if (s.bi_valid > Buf_size - length) {
        s.bi_buf |= value << s.bi_valid & 65535;
        put_short(s, s.bi_buf);
        s.bi_buf = value >> Buf_size - s.bi_valid;
        s.bi_valid += length - Buf_size;
      } else {
        s.bi_buf |= value << s.bi_valid & 65535;
        s.bi_valid += length;
      }
    };
    send_code = (s, c, tree) => {
      send_bits(
        s,
        tree[c * 2],
        tree[c * 2 + 1]
        /*.Len*/
      );
    };
    bi_reverse = (code, len) => {
      let res = 0;
      do {
        res |= code & 1;
        code >>>= 1;
        res <<= 1;
      } while (--len > 0);
      return res >>> 1;
    };
    bi_flush = (s) => {
      if (s.bi_valid === 16) {
        put_short(s, s.bi_buf);
        s.bi_buf = 0;
        s.bi_valid = 0;
      } else if (s.bi_valid >= 8) {
        s.pending_buf[s.pending++] = s.bi_buf & 255;
        s.bi_buf >>= 8;
        s.bi_valid -= 8;
      }
    };
    gen_bitlen = (s, desc) => {
      const tree = desc.dyn_tree;
      const max_code = desc.max_code;
      const stree = desc.stat_desc.static_tree;
      const has_stree = desc.stat_desc.has_stree;
      const extra = desc.stat_desc.extra_bits;
      const base = desc.stat_desc.extra_base;
      const max_length = desc.stat_desc.max_length;
      let h;
      let n, m;
      let bits;
      let xbits;
      let f;
      let overflow = 0;
      for (bits = 0; bits <= MAX_BITS$1; bits++) {
        s.bl_count[bits] = 0;
      }
      tree[s.heap[s.heap_max] * 2 + 1] = 0;
      for (h = s.heap_max + 1; h < HEAP_SIZE$1; h++) {
        n = s.heap[h];
        bits = tree[tree[n * 2 + 1] * 2 + 1] + 1;
        if (bits > max_length) {
          bits = max_length;
          overflow++;
        }
        tree[n * 2 + 1] = bits;
        if (n > max_code) {
          continue;
        }
        s.bl_count[bits]++;
        xbits = 0;
        if (n >= base) {
          xbits = extra[n - base];
        }
        f = tree[n * 2];
        s.opt_len += f * (bits + xbits);
        if (has_stree) {
          s.static_len += f * (stree[n * 2 + 1] + xbits);
        }
      }
      if (overflow === 0) {
        return;
      }
      do {
        bits = max_length - 1;
        while (s.bl_count[bits] === 0) {
          bits--;
        }
        s.bl_count[bits]--;
        s.bl_count[bits + 1] += 2;
        s.bl_count[max_length]--;
        overflow -= 2;
      } while (overflow > 0);
      for (bits = max_length; bits !== 0; bits--) {
        n = s.bl_count[bits];
        while (n !== 0) {
          m = s.heap[--h];
          if (m > max_code) {
            continue;
          }
          if (tree[m * 2 + 1] !== bits) {
            s.opt_len += (bits - tree[m * 2 + 1]) * tree[m * 2];
            tree[m * 2 + 1] = bits;
          }
          n--;
        }
      }
    };
    gen_codes = (tree, max_code, bl_count) => {
      const next_code = new Array(MAX_BITS$1 + 1);
      let code = 0;
      let bits;
      let n;
      for (bits = 1; bits <= MAX_BITS$1; bits++) {
        code = code + bl_count[bits - 1] << 1;
        next_code[bits] = code;
      }
      for (n = 0; n <= max_code; n++) {
        let len = tree[n * 2 + 1];
        if (len === 0) {
          continue;
        }
        tree[n * 2] = bi_reverse(next_code[len]++, len);
      }
    };
    tr_static_init = () => {
      let n;
      let bits;
      let length;
      let code;
      let dist;
      const bl_count = new Array(MAX_BITS$1 + 1);
      length = 0;
      for (code = 0; code < LENGTH_CODES$1 - 1; code++) {
        base_length[code] = length;
        for (n = 0; n < 1 << extra_lbits[code]; n++) {
          _length_code[length++] = code;
        }
      }
      _length_code[length - 1] = code;
      dist = 0;
      for (code = 0; code < 16; code++) {
        base_dist[code] = dist;
        for (n = 0; n < 1 << extra_dbits[code]; n++) {
          _dist_code[dist++] = code;
        }
      }
      dist >>= 7;
      for (; code < D_CODES$1; code++) {
        base_dist[code] = dist << 7;
        for (n = 0; n < 1 << extra_dbits[code] - 7; n++) {
          _dist_code[256 + dist++] = code;
        }
      }
      for (bits = 0; bits <= MAX_BITS$1; bits++) {
        bl_count[bits] = 0;
      }
      n = 0;
      while (n <= 143) {
        static_ltree[n * 2 + 1] = 8;
        n++;
        bl_count[8]++;
      }
      while (n <= 255) {
        static_ltree[n * 2 + 1] = 9;
        n++;
        bl_count[9]++;
      }
      while (n <= 279) {
        static_ltree[n * 2 + 1] = 7;
        n++;
        bl_count[7]++;
      }
      while (n <= 287) {
        static_ltree[n * 2 + 1] = 8;
        n++;
        bl_count[8]++;
      }
      gen_codes(static_ltree, L_CODES$1 + 1, bl_count);
      for (n = 0; n < D_CODES$1; n++) {
        static_dtree[n * 2 + 1] = 5;
        static_dtree[n * 2] = bi_reverse(n, 5);
      }
      static_l_desc = new StaticTreeDesc(static_ltree, extra_lbits, LITERALS$1 + 1, L_CODES$1, MAX_BITS$1);
      static_d_desc = new StaticTreeDesc(static_dtree, extra_dbits, 0, D_CODES$1, MAX_BITS$1);
      static_bl_desc = new StaticTreeDesc(new Array(0), extra_blbits, 0, BL_CODES$1, MAX_BL_BITS);
    };
    init_block = (s) => {
      let n;
      for (n = 0; n < L_CODES$1; n++) {
        s.dyn_ltree[n * 2] = 0;
      }
      for (n = 0; n < D_CODES$1; n++) {
        s.dyn_dtree[n * 2] = 0;
      }
      for (n = 0; n < BL_CODES$1; n++) {
        s.bl_tree[n * 2] = 0;
      }
      s.dyn_ltree[END_BLOCK * 2] = 1;
      s.opt_len = s.static_len = 0;
      s.sym_next = s.matches = 0;
    };
    bi_windup = (s) => {
      if (s.bi_valid > 8) {
        put_short(s, s.bi_buf);
      } else if (s.bi_valid > 0) {
        s.pending_buf[s.pending++] = s.bi_buf;
      }
      s.bi_buf = 0;
      s.bi_valid = 0;
    };
    smaller = (tree, n, m, depth) => {
      const _n2 = n * 2;
      const _m2 = m * 2;
      return tree[_n2] < tree[_m2] || tree[_n2] === tree[_m2] && depth[n] <= depth[m];
    };
    pqdownheap = (s, tree, k) => {
      const v = s.heap[k];
      let j = k << 1;
      while (j <= s.heap_len) {
        if (j < s.heap_len && smaller(tree, s.heap[j + 1], s.heap[j], s.depth)) {
          j++;
        }
        if (smaller(tree, v, s.heap[j], s.depth)) {
          break;
        }
        s.heap[k] = s.heap[j];
        k = j;
        j <<= 1;
      }
      s.heap[k] = v;
    };
    compress_block = (s, ltree, dtree) => {
      let dist;
      let lc;
      let sx = 0;
      let code;
      let extra;
      if (s.sym_next !== 0) {
        do {
          dist = s.pending_buf[s.sym_buf + sx++] & 255;
          dist += (s.pending_buf[s.sym_buf + sx++] & 255) << 8;
          lc = s.pending_buf[s.sym_buf + sx++];
          if (dist === 0) {
            send_code(s, lc, ltree);
          } else {
            code = _length_code[lc];
            send_code(s, code + LITERALS$1 + 1, ltree);
            extra = extra_lbits[code];
            if (extra !== 0) {
              lc -= base_length[code];
              send_bits(s, lc, extra);
            }
            dist--;
            code = d_code(dist);
            send_code(s, code, dtree);
            extra = extra_dbits[code];
            if (extra !== 0) {
              dist -= base_dist[code];
              send_bits(s, dist, extra);
            }
          }
        } while (sx < s.sym_next);
      }
      send_code(s, END_BLOCK, ltree);
    };
    build_tree = (s, desc) => {
      const tree = desc.dyn_tree;
      const stree = desc.stat_desc.static_tree;
      const has_stree = desc.stat_desc.has_stree;
      const elems = desc.stat_desc.elems;
      let n, m;
      let max_code = -1;
      let node;
      s.heap_len = 0;
      s.heap_max = HEAP_SIZE$1;
      for (n = 0; n < elems; n++) {
        if (tree[n * 2] !== 0) {
          s.heap[++s.heap_len] = max_code = n;
          s.depth[n] = 0;
        } else {
          tree[n * 2 + 1] = 0;
        }
      }
      while (s.heap_len < 2) {
        node = s.heap[++s.heap_len] = max_code < 2 ? ++max_code : 0;
        tree[node * 2] = 1;
        s.depth[node] = 0;
        s.opt_len--;
        if (has_stree) {
          s.static_len -= stree[node * 2 + 1];
        }
      }
      desc.max_code = max_code;
      for (n = s.heap_len >> 1; n >= 1; n--) {
        pqdownheap(s, tree, n);
      }
      node = elems;
      do {
        n = s.heap[
          1
          /*SMALLEST*/
        ];
        s.heap[
          1
          /*SMALLEST*/
        ] = s.heap[s.heap_len--];
        pqdownheap(
          s,
          tree,
          1
          /*SMALLEST*/
        );
        m = s.heap[
          1
          /*SMALLEST*/
        ];
        s.heap[--s.heap_max] = n;
        s.heap[--s.heap_max] = m;
        tree[node * 2] = tree[n * 2] + tree[m * 2];
        s.depth[node] = (s.depth[n] >= s.depth[m] ? s.depth[n] : s.depth[m]) + 1;
        tree[n * 2 + 1] = tree[m * 2 + 1] = node;
        s.heap[
          1
          /*SMALLEST*/
        ] = node++;
        pqdownheap(
          s,
          tree,
          1
          /*SMALLEST*/
        );
      } while (s.heap_len >= 2);
      s.heap[--s.heap_max] = s.heap[
        1
        /*SMALLEST*/
      ];
      gen_bitlen(s, desc);
      gen_codes(tree, max_code, s.bl_count);
    };
    scan_tree = (s, tree, max_code) => {
      let n;
      let prevlen = -1;
      let curlen;
      let nextlen = tree[0 * 2 + 1];
      let count = 0;
      let max_count = 7;
      let min_count = 4;
      if (nextlen === 0) {
        max_count = 138;
        min_count = 3;
      }
      tree[(max_code + 1) * 2 + 1] = 65535;
      for (n = 0; n <= max_code; n++) {
        curlen = nextlen;
        nextlen = tree[(n + 1) * 2 + 1];
        if (++count < max_count && curlen === nextlen) {
          continue;
        } else if (count < min_count) {
          s.bl_tree[curlen * 2] += count;
        } else if (curlen !== 0) {
          if (curlen !== prevlen) {
            s.bl_tree[curlen * 2]++;
          }
          s.bl_tree[REP_3_6 * 2]++;
        } else if (count <= 10) {
          s.bl_tree[REPZ_3_10 * 2]++;
        } else {
          s.bl_tree[REPZ_11_138 * 2]++;
        }
        count = 0;
        prevlen = curlen;
        if (nextlen === 0) {
          max_count = 138;
          min_count = 3;
        } else if (curlen === nextlen) {
          max_count = 6;
          min_count = 3;
        } else {
          max_count = 7;
          min_count = 4;
        }
      }
    };
    send_tree = (s, tree, max_code) => {
      let n;
      let prevlen = -1;
      let curlen;
      let nextlen = tree[0 * 2 + 1];
      let count = 0;
      let max_count = 7;
      let min_count = 4;
      if (nextlen === 0) {
        max_count = 138;
        min_count = 3;
      }
      for (n = 0; n <= max_code; n++) {
        curlen = nextlen;
        nextlen = tree[(n + 1) * 2 + 1];
        if (++count < max_count && curlen === nextlen) {
          continue;
        } else if (count < min_count) {
          do {
            send_code(s, curlen, s.bl_tree);
          } while (--count !== 0);
        } else if (curlen !== 0) {
          if (curlen !== prevlen) {
            send_code(s, curlen, s.bl_tree);
            count--;
          }
          send_code(s, REP_3_6, s.bl_tree);
          send_bits(s, count - 3, 2);
        } else if (count <= 10) {
          send_code(s, REPZ_3_10, s.bl_tree);
          send_bits(s, count - 3, 3);
        } else {
          send_code(s, REPZ_11_138, s.bl_tree);
          send_bits(s, count - 11, 7);
        }
        count = 0;
        prevlen = curlen;
        if (nextlen === 0) {
          max_count = 138;
          min_count = 3;
        } else if (curlen === nextlen) {
          max_count = 6;
          min_count = 3;
        } else {
          max_count = 7;
          min_count = 4;
        }
      }
    };
    build_bl_tree = (s) => {
      let max_blindex;
      scan_tree(s, s.dyn_ltree, s.l_desc.max_code);
      scan_tree(s, s.dyn_dtree, s.d_desc.max_code);
      build_tree(s, s.bl_desc);
      for (max_blindex = BL_CODES$1 - 1; max_blindex >= 3; max_blindex--) {
        if (s.bl_tree[bl_order[max_blindex] * 2 + 1] !== 0) {
          break;
        }
      }
      s.opt_len += 3 * (max_blindex + 1) + 5 + 5 + 4;
      return max_blindex;
    };
    send_all_trees = (s, lcodes, dcodes, blcodes) => {
      let rank2;
      send_bits(s, lcodes - 257, 5);
      send_bits(s, dcodes - 1, 5);
      send_bits(s, blcodes - 4, 4);
      for (rank2 = 0; rank2 < blcodes; rank2++) {
        send_bits(s, s.bl_tree[bl_order[rank2] * 2 + 1], 3);
      }
      send_tree(s, s.dyn_ltree, lcodes - 1);
      send_tree(s, s.dyn_dtree, dcodes - 1);
    };
    detect_data_type = (s) => {
      let block_mask = 4093624447;
      let n;
      for (n = 0; n <= 31; n++, block_mask >>>= 1) {
        if (block_mask & 1 && s.dyn_ltree[n * 2] !== 0) {
          return Z_BINARY;
        }
      }
      if (s.dyn_ltree[9 * 2] !== 0 || s.dyn_ltree[10 * 2] !== 0 || s.dyn_ltree[13 * 2] !== 0) {
        return Z_TEXT;
      }
      for (n = 32; n < LITERALS$1; n++) {
        if (s.dyn_ltree[n * 2] !== 0) {
          return Z_TEXT;
        }
      }
      return Z_BINARY;
    };
    static_init_done = false;
    _tr_init$1 = (s) => {
      if (!static_init_done) {
        tr_static_init();
        static_init_done = true;
      }
      s.l_desc = new TreeDesc(s.dyn_ltree, static_l_desc);
      s.d_desc = new TreeDesc(s.dyn_dtree, static_d_desc);
      s.bl_desc = new TreeDesc(s.bl_tree, static_bl_desc);
      s.bi_buf = 0;
      s.bi_valid = 0;
      init_block(s);
    };
    _tr_stored_block$1 = (s, buf, stored_len, last) => {
      send_bits(s, (STORED_BLOCK << 1) + (last ? 1 : 0), 3);
      bi_windup(s);
      put_short(s, stored_len);
      put_short(s, ~stored_len);
      if (stored_len) {
        s.pending_buf.set(s.window.subarray(buf, buf + stored_len), s.pending);
      }
      s.pending += stored_len;
    };
    _tr_align$1 = (s) => {
      send_bits(s, STATIC_TREES << 1, 3);
      send_code(s, END_BLOCK, static_ltree);
      bi_flush(s);
    };
    _tr_flush_block$1 = (s, buf, stored_len, last) => {
      let opt_lenb, static_lenb;
      let max_blindex = 0;
      if (s.level > 0) {
        if (s.strm.data_type === Z_UNKNOWN$1) {
          s.strm.data_type = detect_data_type(s);
        }
        build_tree(s, s.l_desc);
        build_tree(s, s.d_desc);
        max_blindex = build_bl_tree(s);
        opt_lenb = s.opt_len + 3 + 7 >>> 3;
        static_lenb = s.static_len + 3 + 7 >>> 3;
        if (static_lenb <= opt_lenb) {
          opt_lenb = static_lenb;
        }
      } else {
        opt_lenb = static_lenb = stored_len + 5;
      }
      if (stored_len + 4 <= opt_lenb && buf !== -1) {
        _tr_stored_block$1(s, buf, stored_len, last);
      } else if (s.strategy === Z_FIXED$1 || static_lenb === opt_lenb) {
        send_bits(s, (STATIC_TREES << 1) + (last ? 1 : 0), 3);
        compress_block(s, static_ltree, static_dtree);
      } else {
        send_bits(s, (DYN_TREES << 1) + (last ? 1 : 0), 3);
        send_all_trees(s, s.l_desc.max_code + 1, s.d_desc.max_code + 1, max_blindex + 1);
        compress_block(s, s.dyn_ltree, s.dyn_dtree);
      }
      init_block(s);
      if (last) {
        bi_windup(s);
      }
    };
    _tr_tally$1 = (s, dist, lc) => {
      s.pending_buf[s.sym_buf + s.sym_next++] = dist;
      s.pending_buf[s.sym_buf + s.sym_next++] = dist >> 8;
      s.pending_buf[s.sym_buf + s.sym_next++] = lc;
      if (dist === 0) {
        s.dyn_ltree[lc * 2]++;
      } else {
        s.matches++;
        dist--;
        s.dyn_ltree[(_length_code[lc] + LITERALS$1 + 1) * 2]++;
        s.dyn_dtree[d_code(dist) * 2]++;
      }
      return s.sym_next === s.sym_end;
    };
    _tr_init_1 = _tr_init$1;
    _tr_stored_block_1 = _tr_stored_block$1;
    _tr_flush_block_1 = _tr_flush_block$1;
    _tr_tally_1 = _tr_tally$1;
    _tr_align_1 = _tr_align$1;
    trees = {
      _tr_init: _tr_init_1,
      _tr_stored_block: _tr_stored_block_1,
      _tr_flush_block: _tr_flush_block_1,
      _tr_tally: _tr_tally_1,
      _tr_align: _tr_align_1
    };
    adler32 = (adler, buf, len, pos) => {
      let s1 = adler & 65535 | 0, s2 = adler >>> 16 & 65535 | 0, n = 0;
      while (len !== 0) {
        n = len > 2e3 ? 2e3 : len;
        len -= n;
        do {
          s1 = s1 + buf[pos++] | 0;
          s2 = s2 + s1 | 0;
        } while (--n);
        s1 %= 65521;
        s2 %= 65521;
      }
      return s1 | s2 << 16 | 0;
    };
    adler32_1 = adler32;
    makeTable = () => {
      let c, table = [];
      for (var n = 0; n < 256; n++) {
        c = n;
        for (var k = 0; k < 8; k++) {
          c = c & 1 ? 3988292384 ^ c >>> 1 : c >>> 1;
        }
        table[n] = c;
      }
      return table;
    };
    crcTable = new Uint32Array(makeTable());
    crc32 = (crc, buf, len, pos) => {
      const t = crcTable;
      const end = pos + len;
      crc ^= -1;
      for (let i = pos; i < end; i++) {
        crc = crc >>> 8 ^ t[(crc ^ buf[i]) & 255];
      }
      return crc ^ -1;
    };
    crc32_1 = crc32;
    messages = {
      2: "need dictionary",
      /* Z_NEED_DICT       2  */
      1: "stream end",
      /* Z_STREAM_END      1  */
      0: "",
      /* Z_OK              0  */
      "-1": "file error",
      /* Z_ERRNO         (-1) */
      "-2": "stream error",
      /* Z_STREAM_ERROR  (-2) */
      "-3": "data error",
      /* Z_DATA_ERROR    (-3) */
      "-4": "insufficient memory",
      /* Z_MEM_ERROR     (-4) */
      "-5": "buffer error",
      /* Z_BUF_ERROR     (-5) */
      "-6": "incompatible version"
      /* Z_VERSION_ERROR (-6) */
    };
    constants$2 = {
      /* Allowed flush values; see deflate() and inflate() below for details */
      Z_NO_FLUSH: 0,
      Z_PARTIAL_FLUSH: 1,
      Z_SYNC_FLUSH: 2,
      Z_FULL_FLUSH: 3,
      Z_FINISH: 4,
      Z_BLOCK: 5,
      Z_TREES: 6,
      /* Return codes for the compression/decompression functions. Negative values
      * are errors, positive values are used for special but normal events.
      */
      Z_OK: 0,
      Z_STREAM_END: 1,
      Z_NEED_DICT: 2,
      Z_ERRNO: -1,
      Z_STREAM_ERROR: -2,
      Z_DATA_ERROR: -3,
      Z_MEM_ERROR: -4,
      Z_BUF_ERROR: -5,
      //Z_VERSION_ERROR: -6,
      /* compression levels */
      Z_NO_COMPRESSION: 0,
      Z_BEST_SPEED: 1,
      Z_BEST_COMPRESSION: 9,
      Z_DEFAULT_COMPRESSION: -1,
      Z_FILTERED: 1,
      Z_HUFFMAN_ONLY: 2,
      Z_RLE: 3,
      Z_FIXED: 4,
      Z_DEFAULT_STRATEGY: 0,
      /* Possible values of the data_type field (though see inflate()) */
      Z_BINARY: 0,
      Z_TEXT: 1,
      //Z_ASCII:                1, // = Z_TEXT (deprecated)
      Z_UNKNOWN: 2,
      /* The deflate compression method */
      Z_DEFLATED: 8
      //Z_NULL:                 null // Use -1 or null inline, depending on var type
    };
    ({ _tr_init, _tr_stored_block, _tr_flush_block, _tr_tally, _tr_align } = trees);
    ({
      Z_NO_FLUSH: Z_NO_FLUSH$2,
      Z_PARTIAL_FLUSH,
      Z_FULL_FLUSH: Z_FULL_FLUSH$1,
      Z_FINISH: Z_FINISH$3,
      Z_BLOCK: Z_BLOCK$1,
      Z_OK: Z_OK$3,
      Z_STREAM_END: Z_STREAM_END$3,
      Z_STREAM_ERROR: Z_STREAM_ERROR$2,
      Z_DATA_ERROR: Z_DATA_ERROR$2,
      Z_BUF_ERROR: Z_BUF_ERROR$1,
      Z_DEFAULT_COMPRESSION: Z_DEFAULT_COMPRESSION$1,
      Z_FILTERED,
      Z_HUFFMAN_ONLY,
      Z_RLE,
      Z_FIXED,
      Z_DEFAULT_STRATEGY: Z_DEFAULT_STRATEGY$1,
      Z_UNKNOWN,
      Z_DEFLATED: Z_DEFLATED$2
    } = constants$2);
    MAX_MEM_LEVEL = 9;
    MAX_WBITS$1 = 15;
    DEF_MEM_LEVEL = 8;
    LENGTH_CODES = 29;
    LITERALS = 256;
    L_CODES = LITERALS + 1 + LENGTH_CODES;
    D_CODES = 30;
    BL_CODES = 19;
    HEAP_SIZE = 2 * L_CODES + 1;
    MAX_BITS = 15;
    MIN_MATCH = 3;
    MAX_MATCH = 258;
    MIN_LOOKAHEAD = MAX_MATCH + MIN_MATCH + 1;
    PRESET_DICT = 32;
    INIT_STATE = 42;
    GZIP_STATE = 57;
    EXTRA_STATE = 69;
    NAME_STATE = 73;
    COMMENT_STATE = 91;
    HCRC_STATE = 103;
    BUSY_STATE = 113;
    FINISH_STATE = 666;
    BS_NEED_MORE = 1;
    BS_BLOCK_DONE = 2;
    BS_FINISH_STARTED = 3;
    BS_FINISH_DONE = 4;
    OS_CODE = 3;
    err = (strm, errorCode) => {
      strm.msg = messages[errorCode];
      return errorCode;
    };
    rank = (f) => {
      return f * 2 - (f > 4 ? 9 : 0);
    };
    zero = (buf) => {
      let len = buf.length;
      while (--len >= 0) {
        buf[len] = 0;
      }
    };
    slide_hash = (s) => {
      let n, m;
      let p;
      let wsize = s.w_size;
      n = s.hash_size;
      p = n;
      do {
        m = s.head[--p];
        s.head[p] = m >= wsize ? m - wsize : 0;
      } while (--n);
      n = wsize;
      p = n;
      do {
        m = s.prev[--p];
        s.prev[p] = m >= wsize ? m - wsize : 0;
      } while (--n);
    };
    HASH_ZLIB = (s, prev, data) => (prev << s.hash_shift ^ data) & s.hash_mask;
    HASH = HASH_ZLIB;
    flush_pending = (strm) => {
      const s = strm.state;
      let len = s.pending;
      if (len > strm.avail_out) {
        len = strm.avail_out;
      }
      if (len === 0) {
        return;
      }
      strm.output.set(s.pending_buf.subarray(s.pending_out, s.pending_out + len), strm.next_out);
      strm.next_out += len;
      s.pending_out += len;
      strm.total_out += len;
      strm.avail_out -= len;
      s.pending -= len;
      if (s.pending === 0) {
        s.pending_out = 0;
      }
    };
    flush_block_only = (s, last) => {
      _tr_flush_block(s, s.block_start >= 0 ? s.block_start : -1, s.strstart - s.block_start, last);
      s.block_start = s.strstart;
      flush_pending(s.strm);
    };
    put_byte = (s, b) => {
      s.pending_buf[s.pending++] = b;
    };
    putShortMSB = (s, b) => {
      s.pending_buf[s.pending++] = b >>> 8 & 255;
      s.pending_buf[s.pending++] = b & 255;
    };
    read_buf = (strm, buf, start, size) => {
      let len = strm.avail_in;
      if (len > size) {
        len = size;
      }
      if (len === 0) {
        return 0;
      }
      strm.avail_in -= len;
      buf.set(strm.input.subarray(strm.next_in, strm.next_in + len), start);
      if (strm.state.wrap === 1) {
        strm.adler = adler32_1(strm.adler, buf, len, start);
      } else if (strm.state.wrap === 2) {
        strm.adler = crc32_1(strm.adler, buf, len, start);
      }
      strm.next_in += len;
      strm.total_in += len;
      return len;
    };
    longest_match = (s, cur_match) => {
      let chain_length = s.max_chain_length;
      let scan = s.strstart;
      let match;
      let len;
      let best_len = s.prev_length;
      let nice_match = s.nice_match;
      const limit = s.strstart > s.w_size - MIN_LOOKAHEAD ? s.strstart - (s.w_size - MIN_LOOKAHEAD) : 0;
      const _win = s.window;
      const wmask = s.w_mask;
      const prev = s.prev;
      const strend = s.strstart + MAX_MATCH;
      let scan_end1 = _win[scan + best_len - 1];
      let scan_end = _win[scan + best_len];
      if (s.prev_length >= s.good_match) {
        chain_length >>= 2;
      }
      if (nice_match > s.lookahead) {
        nice_match = s.lookahead;
      }
      do {
        match = cur_match;
        if (_win[match + best_len] !== scan_end || _win[match + best_len - 1] !== scan_end1 || _win[match] !== _win[scan] || _win[++match] !== _win[scan + 1]) {
          continue;
        }
        scan += 2;
        match++;
        do {
        } while (_win[++scan] === _win[++match] && _win[++scan] === _win[++match] && _win[++scan] === _win[++match] && _win[++scan] === _win[++match] && _win[++scan] === _win[++match] && _win[++scan] === _win[++match] && _win[++scan] === _win[++match] && _win[++scan] === _win[++match] && scan < strend);
        len = MAX_MATCH - (strend - scan);
        scan = strend - MAX_MATCH;
        if (len > best_len) {
          s.match_start = cur_match;
          best_len = len;
          if (len >= nice_match) {
            break;
          }
          scan_end1 = _win[scan + best_len - 1];
          scan_end = _win[scan + best_len];
        }
      } while ((cur_match = prev[cur_match & wmask]) > limit && --chain_length !== 0);
      if (best_len <= s.lookahead) {
        return best_len;
      }
      return s.lookahead;
    };
    fill_window = (s) => {
      const _w_size = s.w_size;
      let n, more, str;
      do {
        more = s.window_size - s.lookahead - s.strstart;
        if (s.strstart >= _w_size + (_w_size - MIN_LOOKAHEAD)) {
          s.window.set(s.window.subarray(_w_size, _w_size + _w_size - more), 0);
          s.match_start -= _w_size;
          s.strstart -= _w_size;
          s.block_start -= _w_size;
          if (s.insert > s.strstart) {
            s.insert = s.strstart;
          }
          slide_hash(s);
          more += _w_size;
        }
        if (s.strm.avail_in === 0) {
          break;
        }
        n = read_buf(s.strm, s.window, s.strstart + s.lookahead, more);
        s.lookahead += n;
        if (s.lookahead + s.insert >= MIN_MATCH) {
          str = s.strstart - s.insert;
          s.ins_h = s.window[str];
          s.ins_h = HASH(s, s.ins_h, s.window[str + 1]);
          while (s.insert) {
            s.ins_h = HASH(s, s.ins_h, s.window[str + MIN_MATCH - 1]);
            s.prev[str & s.w_mask] = s.head[s.ins_h];
            s.head[s.ins_h] = str;
            str++;
            s.insert--;
            if (s.lookahead + s.insert < MIN_MATCH) {
              break;
            }
          }
        }
      } while (s.lookahead < MIN_LOOKAHEAD && s.strm.avail_in !== 0);
    };
    deflate_stored = (s, flush) => {
      let min_block = s.pending_buf_size - 5 > s.w_size ? s.w_size : s.pending_buf_size - 5;
      let len, left, have, last = 0;
      let used = s.strm.avail_in;
      do {
        len = 65535;
        have = s.bi_valid + 42 >> 3;
        if (s.strm.avail_out < have) {
          break;
        }
        have = s.strm.avail_out - have;
        left = s.strstart - s.block_start;
        if (len > left + s.strm.avail_in) {
          len = left + s.strm.avail_in;
        }
        if (len > have) {
          len = have;
        }
        if (len < min_block && (len === 0 && flush !== Z_FINISH$3 || flush === Z_NO_FLUSH$2 || len !== left + s.strm.avail_in)) {
          break;
        }
        last = flush === Z_FINISH$3 && len === left + s.strm.avail_in ? 1 : 0;
        _tr_stored_block(s, 0, 0, last);
        s.pending_buf[s.pending - 4] = len;
        s.pending_buf[s.pending - 3] = len >> 8;
        s.pending_buf[s.pending - 2] = ~len;
        s.pending_buf[s.pending - 1] = ~len >> 8;
        flush_pending(s.strm);
        if (left) {
          if (left > len) {
            left = len;
          }
          s.strm.output.set(s.window.subarray(s.block_start, s.block_start + left), s.strm.next_out);
          s.strm.next_out += left;
          s.strm.avail_out -= left;
          s.strm.total_out += left;
          s.block_start += left;
          len -= left;
        }
        if (len) {
          read_buf(s.strm, s.strm.output, s.strm.next_out, len);
          s.strm.next_out += len;
          s.strm.avail_out -= len;
          s.strm.total_out += len;
        }
      } while (last === 0);
      used -= s.strm.avail_in;
      if (used) {
        if (used >= s.w_size) {
          s.matches = 2;
          s.window.set(s.strm.input.subarray(s.strm.next_in - s.w_size, s.strm.next_in), 0);
          s.strstart = s.w_size;
          s.insert = s.strstart;
        } else {
          if (s.window_size - s.strstart <= used) {
            s.strstart -= s.w_size;
            s.window.set(s.window.subarray(s.w_size, s.w_size + s.strstart), 0);
            if (s.matches < 2) {
              s.matches++;
            }
            if (s.insert > s.strstart) {
              s.insert = s.strstart;
            }
          }
          s.window.set(s.strm.input.subarray(s.strm.next_in - used, s.strm.next_in), s.strstart);
          s.strstart += used;
          s.insert += used > s.w_size - s.insert ? s.w_size - s.insert : used;
        }
        s.block_start = s.strstart;
      }
      if (s.high_water < s.strstart) {
        s.high_water = s.strstart;
      }
      if (last) {
        return BS_FINISH_DONE;
      }
      if (flush !== Z_NO_FLUSH$2 && flush !== Z_FINISH$3 && s.strm.avail_in === 0 && s.strstart === s.block_start) {
        return BS_BLOCK_DONE;
      }
      have = s.window_size - s.strstart;
      if (s.strm.avail_in > have && s.block_start >= s.w_size) {
        s.block_start -= s.w_size;
        s.strstart -= s.w_size;
        s.window.set(s.window.subarray(s.w_size, s.w_size + s.strstart), 0);
        if (s.matches < 2) {
          s.matches++;
        }
        have += s.w_size;
        if (s.insert > s.strstart) {
          s.insert = s.strstart;
        }
      }
      if (have > s.strm.avail_in) {
        have = s.strm.avail_in;
      }
      if (have) {
        read_buf(s.strm, s.window, s.strstart, have);
        s.strstart += have;
        s.insert += have > s.w_size - s.insert ? s.w_size - s.insert : have;
      }
      if (s.high_water < s.strstart) {
        s.high_water = s.strstart;
      }
      have = s.bi_valid + 42 >> 3;
      have = s.pending_buf_size - have > 65535 ? 65535 : s.pending_buf_size - have;
      min_block = have > s.w_size ? s.w_size : have;
      left = s.strstart - s.block_start;
      if (left >= min_block || (left || flush === Z_FINISH$3) && flush !== Z_NO_FLUSH$2 && s.strm.avail_in === 0 && left <= have) {
        len = left > have ? have : left;
        last = flush === Z_FINISH$3 && s.strm.avail_in === 0 && len === left ? 1 : 0;
        _tr_stored_block(s, s.block_start, len, last);
        s.block_start += len;
        flush_pending(s.strm);
      }
      return last ? BS_FINISH_STARTED : BS_NEED_MORE;
    };
    deflate_fast = (s, flush) => {
      let hash_head;
      let bflush;
      for (; ; ) {
        if (s.lookahead < MIN_LOOKAHEAD) {
          fill_window(s);
          if (s.lookahead < MIN_LOOKAHEAD && flush === Z_NO_FLUSH$2) {
            return BS_NEED_MORE;
          }
          if (s.lookahead === 0) {
            break;
          }
        }
        hash_head = 0;
        if (s.lookahead >= MIN_MATCH) {
          s.ins_h = HASH(s, s.ins_h, s.window[s.strstart + MIN_MATCH - 1]);
          hash_head = s.prev[s.strstart & s.w_mask] = s.head[s.ins_h];
          s.head[s.ins_h] = s.strstart;
        }
        if (hash_head !== 0 && s.strstart - hash_head <= s.w_size - MIN_LOOKAHEAD) {
          s.match_length = longest_match(s, hash_head);
        }
        if (s.match_length >= MIN_MATCH) {
          bflush = _tr_tally(s, s.strstart - s.match_start, s.match_length - MIN_MATCH);
          s.lookahead -= s.match_length;
          if (s.match_length <= s.max_lazy_match && s.lookahead >= MIN_MATCH) {
            s.match_length--;
            do {
              s.strstart++;
              s.ins_h = HASH(s, s.ins_h, s.window[s.strstart + MIN_MATCH - 1]);
              hash_head = s.prev[s.strstart & s.w_mask] = s.head[s.ins_h];
              s.head[s.ins_h] = s.strstart;
            } while (--s.match_length !== 0);
            s.strstart++;
          } else {
            s.strstart += s.match_length;
            s.match_length = 0;
            s.ins_h = s.window[s.strstart];
            s.ins_h = HASH(s, s.ins_h, s.window[s.strstart + 1]);
          }
        } else {
          bflush = _tr_tally(s, 0, s.window[s.strstart]);
          s.lookahead--;
          s.strstart++;
        }
        if (bflush) {
          flush_block_only(s, false);
          if (s.strm.avail_out === 0) {
            return BS_NEED_MORE;
          }
        }
      }
      s.insert = s.strstart < MIN_MATCH - 1 ? s.strstart : MIN_MATCH - 1;
      if (flush === Z_FINISH$3) {
        flush_block_only(s, true);
        if (s.strm.avail_out === 0) {
          return BS_FINISH_STARTED;
        }
        return BS_FINISH_DONE;
      }
      if (s.sym_next) {
        flush_block_only(s, false);
        if (s.strm.avail_out === 0) {
          return BS_NEED_MORE;
        }
      }
      return BS_BLOCK_DONE;
    };
    deflate_slow = (s, flush) => {
      let hash_head;
      let bflush;
      let max_insert;
      for (; ; ) {
        if (s.lookahead < MIN_LOOKAHEAD) {
          fill_window(s);
          if (s.lookahead < MIN_LOOKAHEAD && flush === Z_NO_FLUSH$2) {
            return BS_NEED_MORE;
          }
          if (s.lookahead === 0) {
            break;
          }
        }
        hash_head = 0;
        if (s.lookahead >= MIN_MATCH) {
          s.ins_h = HASH(s, s.ins_h, s.window[s.strstart + MIN_MATCH - 1]);
          hash_head = s.prev[s.strstart & s.w_mask] = s.head[s.ins_h];
          s.head[s.ins_h] = s.strstart;
        }
        s.prev_length = s.match_length;
        s.prev_match = s.match_start;
        s.match_length = MIN_MATCH - 1;
        if (hash_head !== 0 && s.prev_length < s.max_lazy_match && s.strstart - hash_head <= s.w_size - MIN_LOOKAHEAD) {
          s.match_length = longest_match(s, hash_head);
          if (s.match_length <= 5 && (s.strategy === Z_FILTERED || s.match_length === MIN_MATCH && s.strstart - s.match_start > 4096)) {
            s.match_length = MIN_MATCH - 1;
          }
        }
        if (s.prev_length >= MIN_MATCH && s.match_length <= s.prev_length) {
          max_insert = s.strstart + s.lookahead - MIN_MATCH;
          bflush = _tr_tally(s, s.strstart - 1 - s.prev_match, s.prev_length - MIN_MATCH);
          s.lookahead -= s.prev_length - 1;
          s.prev_length -= 2;
          do {
            if (++s.strstart <= max_insert) {
              s.ins_h = HASH(s, s.ins_h, s.window[s.strstart + MIN_MATCH - 1]);
              hash_head = s.prev[s.strstart & s.w_mask] = s.head[s.ins_h];
              s.head[s.ins_h] = s.strstart;
            }
          } while (--s.prev_length !== 0);
          s.match_available = 0;
          s.match_length = MIN_MATCH - 1;
          s.strstart++;
          if (bflush) {
            flush_block_only(s, false);
            if (s.strm.avail_out === 0) {
              return BS_NEED_MORE;
            }
          }
        } else if (s.match_available) {
          bflush = _tr_tally(s, 0, s.window[s.strstart - 1]);
          if (bflush) {
            flush_block_only(s, false);
          }
          s.strstart++;
          s.lookahead--;
          if (s.strm.avail_out === 0) {
            return BS_NEED_MORE;
          }
        } else {
          s.match_available = 1;
          s.strstart++;
          s.lookahead--;
        }
      }
      if (s.match_available) {
        bflush = _tr_tally(s, 0, s.window[s.strstart - 1]);
        s.match_available = 0;
      }
      s.insert = s.strstart < MIN_MATCH - 1 ? s.strstart : MIN_MATCH - 1;
      if (flush === Z_FINISH$3) {
        flush_block_only(s, true);
        if (s.strm.avail_out === 0) {
          return BS_FINISH_STARTED;
        }
        return BS_FINISH_DONE;
      }
      if (s.sym_next) {
        flush_block_only(s, false);
        if (s.strm.avail_out === 0) {
          return BS_NEED_MORE;
        }
      }
      return BS_BLOCK_DONE;
    };
    deflate_rle = (s, flush) => {
      let bflush;
      let prev;
      let scan, strend;
      const _win = s.window;
      for (; ; ) {
        if (s.lookahead <= MAX_MATCH) {
          fill_window(s);
          if (s.lookahead <= MAX_MATCH && flush === Z_NO_FLUSH$2) {
            return BS_NEED_MORE;
          }
          if (s.lookahead === 0) {
            break;
          }
        }
        s.match_length = 0;
        if (s.lookahead >= MIN_MATCH && s.strstart > 0) {
          scan = s.strstart - 1;
          prev = _win[scan];
          if (prev === _win[++scan] && prev === _win[++scan] && prev === _win[++scan]) {
            strend = s.strstart + MAX_MATCH;
            do {
            } while (prev === _win[++scan] && prev === _win[++scan] && prev === _win[++scan] && prev === _win[++scan] && prev === _win[++scan] && prev === _win[++scan] && prev === _win[++scan] && prev === _win[++scan] && scan < strend);
            s.match_length = MAX_MATCH - (strend - scan);
            if (s.match_length > s.lookahead) {
              s.match_length = s.lookahead;
            }
          }
        }
        if (s.match_length >= MIN_MATCH) {
          bflush = _tr_tally(s, 1, s.match_length - MIN_MATCH);
          s.lookahead -= s.match_length;
          s.strstart += s.match_length;
          s.match_length = 0;
        } else {
          bflush = _tr_tally(s, 0, s.window[s.strstart]);
          s.lookahead--;
          s.strstart++;
        }
        if (bflush) {
          flush_block_only(s, false);
          if (s.strm.avail_out === 0) {
            return BS_NEED_MORE;
          }
        }
      }
      s.insert = 0;
      if (flush === Z_FINISH$3) {
        flush_block_only(s, true);
        if (s.strm.avail_out === 0) {
          return BS_FINISH_STARTED;
        }
        return BS_FINISH_DONE;
      }
      if (s.sym_next) {
        flush_block_only(s, false);
        if (s.strm.avail_out === 0) {
          return BS_NEED_MORE;
        }
      }
      return BS_BLOCK_DONE;
    };
    deflate_huff = (s, flush) => {
      let bflush;
      for (; ; ) {
        if (s.lookahead === 0) {
          fill_window(s);
          if (s.lookahead === 0) {
            if (flush === Z_NO_FLUSH$2) {
              return BS_NEED_MORE;
            }
            break;
          }
        }
        s.match_length = 0;
        bflush = _tr_tally(s, 0, s.window[s.strstart]);
        s.lookahead--;
        s.strstart++;
        if (bflush) {
          flush_block_only(s, false);
          if (s.strm.avail_out === 0) {
            return BS_NEED_MORE;
          }
        }
      }
      s.insert = 0;
      if (flush === Z_FINISH$3) {
        flush_block_only(s, true);
        if (s.strm.avail_out === 0) {
          return BS_FINISH_STARTED;
        }
        return BS_FINISH_DONE;
      }
      if (s.sym_next) {
        flush_block_only(s, false);
        if (s.strm.avail_out === 0) {
          return BS_NEED_MORE;
        }
      }
      return BS_BLOCK_DONE;
    };
    configuration_table = [
      /*      good lazy nice chain */
      new Config(0, 0, 0, 0, deflate_stored),
      /* 0 store only */
      new Config(4, 4, 8, 4, deflate_fast),
      /* 1 max speed, no lazy matches */
      new Config(4, 5, 16, 8, deflate_fast),
      /* 2 */
      new Config(4, 6, 32, 32, deflate_fast),
      /* 3 */
      new Config(4, 4, 16, 16, deflate_slow),
      /* 4 lazy matches */
      new Config(8, 16, 32, 32, deflate_slow),
      /* 5 */
      new Config(8, 16, 128, 128, deflate_slow),
      /* 6 */
      new Config(8, 32, 128, 256, deflate_slow),
      /* 7 */
      new Config(32, 128, 258, 1024, deflate_slow),
      /* 8 */
      new Config(32, 258, 258, 4096, deflate_slow)
      /* 9 max compression */
    ];
    lm_init = (s) => {
      s.window_size = 2 * s.w_size;
      zero(s.head);
      s.max_lazy_match = configuration_table[s.level].max_lazy;
      s.good_match = configuration_table[s.level].good_length;
      s.nice_match = configuration_table[s.level].nice_length;
      s.max_chain_length = configuration_table[s.level].max_chain;
      s.strstart = 0;
      s.block_start = 0;
      s.lookahead = 0;
      s.insert = 0;
      s.match_length = s.prev_length = MIN_MATCH - 1;
      s.match_available = 0;
      s.ins_h = 0;
    };
    deflateStateCheck = (strm) => {
      if (!strm) {
        return 1;
      }
      const s = strm.state;
      if (!s || s.strm !== strm || s.status !== INIT_STATE && //#ifdef GZIP
      s.status !== GZIP_STATE && //#endif
      s.status !== EXTRA_STATE && s.status !== NAME_STATE && s.status !== COMMENT_STATE && s.status !== HCRC_STATE && s.status !== BUSY_STATE && s.status !== FINISH_STATE) {
        return 1;
      }
      return 0;
    };
    deflateResetKeep = (strm) => {
      if (deflateStateCheck(strm)) {
        return err(strm, Z_STREAM_ERROR$2);
      }
      strm.total_in = strm.total_out = 0;
      strm.data_type = Z_UNKNOWN;
      const s = strm.state;
      s.pending = 0;
      s.pending_out = 0;
      if (s.wrap < 0) {
        s.wrap = -s.wrap;
      }
      s.status = //#ifdef GZIP
      s.wrap === 2 ? GZIP_STATE : (
        //#endif
        s.wrap ? INIT_STATE : BUSY_STATE
      );
      strm.adler = s.wrap === 2 ? 0 : 1;
      s.last_flush = -2;
      _tr_init(s);
      return Z_OK$3;
    };
    deflateReset = (strm) => {
      const ret = deflateResetKeep(strm);
      if (ret === Z_OK$3) {
        lm_init(strm.state);
      }
      return ret;
    };
    deflateSetHeader = (strm, head) => {
      if (deflateStateCheck(strm) || strm.state.wrap !== 2) {
        return Z_STREAM_ERROR$2;
      }
      strm.state.gzhead = head;
      return Z_OK$3;
    };
    deflateInit2 = (strm, level, method, windowBits, memLevel, strategy) => {
      if (!strm) {
        return Z_STREAM_ERROR$2;
      }
      let wrap = 1;
      if (level === Z_DEFAULT_COMPRESSION$1) {
        level = 6;
      }
      if (windowBits < 0) {
        wrap = 0;
        windowBits = -windowBits;
      } else if (windowBits > 15) {
        wrap = 2;
        windowBits -= 16;
      }
      if (memLevel < 1 || memLevel > MAX_MEM_LEVEL || method !== Z_DEFLATED$2 || windowBits < 8 || windowBits > 15 || level < 0 || level > 9 || strategy < 0 || strategy > Z_FIXED || windowBits === 8 && wrap !== 1) {
        return err(strm, Z_STREAM_ERROR$2);
      }
      if (windowBits === 8) {
        windowBits = 9;
      }
      const s = new DeflateState();
      strm.state = s;
      s.strm = strm;
      s.status = INIT_STATE;
      s.wrap = wrap;
      s.gzhead = null;
      s.w_bits = windowBits;
      s.w_size = 1 << s.w_bits;
      s.w_mask = s.w_size - 1;
      s.hash_bits = memLevel + 7;
      s.hash_size = 1 << s.hash_bits;
      s.hash_mask = s.hash_size - 1;
      s.hash_shift = ~~((s.hash_bits + MIN_MATCH - 1) / MIN_MATCH);
      s.window = new Uint8Array(s.w_size * 2);
      s.head = new Uint16Array(s.hash_size);
      s.prev = new Uint16Array(s.w_size);
      s.lit_bufsize = 1 << memLevel + 6;
      s.pending_buf_size = s.lit_bufsize * 4;
      s.pending_buf = new Uint8Array(s.pending_buf_size);
      s.sym_buf = s.lit_bufsize;
      s.sym_end = (s.lit_bufsize - 1) * 3;
      s.level = level;
      s.strategy = strategy;
      s.method = method;
      return deflateReset(strm);
    };
    deflateInit = (strm, level) => {
      return deflateInit2(strm, level, Z_DEFLATED$2, MAX_WBITS$1, DEF_MEM_LEVEL, Z_DEFAULT_STRATEGY$1);
    };
    deflate$2 = (strm, flush) => {
      if (deflateStateCheck(strm) || flush > Z_BLOCK$1 || flush < 0) {
        return strm ? err(strm, Z_STREAM_ERROR$2) : Z_STREAM_ERROR$2;
      }
      const s = strm.state;
      if (!strm.output || strm.avail_in !== 0 && !strm.input || s.status === FINISH_STATE && flush !== Z_FINISH$3) {
        return err(strm, strm.avail_out === 0 ? Z_BUF_ERROR$1 : Z_STREAM_ERROR$2);
      }
      const old_flush = s.last_flush;
      s.last_flush = flush;
      if (s.pending !== 0) {
        flush_pending(strm);
        if (strm.avail_out === 0) {
          s.last_flush = -1;
          return Z_OK$3;
        }
      } else if (strm.avail_in === 0 && rank(flush) <= rank(old_flush) && flush !== Z_FINISH$3) {
        return err(strm, Z_BUF_ERROR$1);
      }
      if (s.status === FINISH_STATE && strm.avail_in !== 0) {
        return err(strm, Z_BUF_ERROR$1);
      }
      if (s.status === INIT_STATE && s.wrap === 0) {
        s.status = BUSY_STATE;
      }
      if (s.status === INIT_STATE) {
        let header = Z_DEFLATED$2 + (s.w_bits - 8 << 4) << 8;
        let level_flags = -1;
        if (s.strategy >= Z_HUFFMAN_ONLY || s.level < 2) {
          level_flags = 0;
        } else if (s.level < 6) {
          level_flags = 1;
        } else if (s.level === 6) {
          level_flags = 2;
        } else {
          level_flags = 3;
        }
        header |= level_flags << 6;
        if (s.strstart !== 0) {
          header |= PRESET_DICT;
        }
        header += 31 - header % 31;
        putShortMSB(s, header);
        if (s.strstart !== 0) {
          putShortMSB(s, strm.adler >>> 16);
          putShortMSB(s, strm.adler & 65535);
        }
        strm.adler = 1;
        s.status = BUSY_STATE;
        flush_pending(strm);
        if (s.pending !== 0) {
          s.last_flush = -1;
          return Z_OK$3;
        }
      }
      if (s.status === GZIP_STATE) {
        strm.adler = 0;
        put_byte(s, 31);
        put_byte(s, 139);
        put_byte(s, 8);
        if (!s.gzhead) {
          put_byte(s, 0);
          put_byte(s, 0);
          put_byte(s, 0);
          put_byte(s, 0);
          put_byte(s, 0);
          put_byte(s, s.level === 9 ? 2 : s.strategy >= Z_HUFFMAN_ONLY || s.level < 2 ? 4 : 0);
          put_byte(s, OS_CODE);
          s.status = BUSY_STATE;
          flush_pending(strm);
          if (s.pending !== 0) {
            s.last_flush = -1;
            return Z_OK$3;
          }
        } else {
          put_byte(
            s,
            (s.gzhead.text ? 1 : 0) + (s.gzhead.hcrc ? 2 : 0) + (!s.gzhead.extra ? 0 : 4) + (!s.gzhead.name ? 0 : 8) + (!s.gzhead.comment ? 0 : 16)
          );
          put_byte(s, s.gzhead.time & 255);
          put_byte(s, s.gzhead.time >> 8 & 255);
          put_byte(s, s.gzhead.time >> 16 & 255);
          put_byte(s, s.gzhead.time >> 24 & 255);
          put_byte(s, s.level === 9 ? 2 : s.strategy >= Z_HUFFMAN_ONLY || s.level < 2 ? 4 : 0);
          put_byte(s, s.gzhead.os & 255);
          if (s.gzhead.extra && s.gzhead.extra.length) {
            put_byte(s, s.gzhead.extra.length & 255);
            put_byte(s, s.gzhead.extra.length >> 8 & 255);
          }
          if (s.gzhead.hcrc) {
            strm.adler = crc32_1(strm.adler, s.pending_buf, s.pending, 0);
          }
          s.gzindex = 0;
          s.status = EXTRA_STATE;
        }
      }
      if (s.status === EXTRA_STATE) {
        if (s.gzhead.extra) {
          let beg = s.pending;
          let left = (s.gzhead.extra.length & 65535) - s.gzindex;
          while (s.pending + left > s.pending_buf_size) {
            let copy = s.pending_buf_size - s.pending;
            s.pending_buf.set(s.gzhead.extra.subarray(s.gzindex, s.gzindex + copy), s.pending);
            s.pending = s.pending_buf_size;
            if (s.gzhead.hcrc && s.pending > beg) {
              strm.adler = crc32_1(strm.adler, s.pending_buf, s.pending - beg, beg);
            }
            s.gzindex += copy;
            flush_pending(strm);
            if (s.pending !== 0) {
              s.last_flush = -1;
              return Z_OK$3;
            }
            beg = 0;
            left -= copy;
          }
          let gzhead_extra = new Uint8Array(s.gzhead.extra);
          s.pending_buf.set(gzhead_extra.subarray(s.gzindex, s.gzindex + left), s.pending);
          s.pending += left;
          if (s.gzhead.hcrc && s.pending > beg) {
            strm.adler = crc32_1(strm.adler, s.pending_buf, s.pending - beg, beg);
          }
          s.gzindex = 0;
        }
        s.status = NAME_STATE;
      }
      if (s.status === NAME_STATE) {
        if (s.gzhead.name) {
          let beg = s.pending;
          let val;
          do {
            if (s.pending === s.pending_buf_size) {
              if (s.gzhead.hcrc && s.pending > beg) {
                strm.adler = crc32_1(strm.adler, s.pending_buf, s.pending - beg, beg);
              }
              flush_pending(strm);
              if (s.pending !== 0) {
                s.last_flush = -1;
                return Z_OK$3;
              }
              beg = 0;
            }
            if (s.gzindex < s.gzhead.name.length) {
              val = s.gzhead.name.charCodeAt(s.gzindex++) & 255;
            } else {
              val = 0;
            }
            put_byte(s, val);
          } while (val !== 0);
          if (s.gzhead.hcrc && s.pending > beg) {
            strm.adler = crc32_1(strm.adler, s.pending_buf, s.pending - beg, beg);
          }
          s.gzindex = 0;
        }
        s.status = COMMENT_STATE;
      }
      if (s.status === COMMENT_STATE) {
        if (s.gzhead.comment) {
          let beg = s.pending;
          let val;
          do {
            if (s.pending === s.pending_buf_size) {
              if (s.gzhead.hcrc && s.pending > beg) {
                strm.adler = crc32_1(strm.adler, s.pending_buf, s.pending - beg, beg);
              }
              flush_pending(strm);
              if (s.pending !== 0) {
                s.last_flush = -1;
                return Z_OK$3;
              }
              beg = 0;
            }
            if (s.gzindex < s.gzhead.comment.length) {
              val = s.gzhead.comment.charCodeAt(s.gzindex++) & 255;
            } else {
              val = 0;
            }
            put_byte(s, val);
          } while (val !== 0);
          if (s.gzhead.hcrc && s.pending > beg) {
            strm.adler = crc32_1(strm.adler, s.pending_buf, s.pending - beg, beg);
          }
        }
        s.status = HCRC_STATE;
      }
      if (s.status === HCRC_STATE) {
        if (s.gzhead.hcrc) {
          if (s.pending + 2 > s.pending_buf_size) {
            flush_pending(strm);
            if (s.pending !== 0) {
              s.last_flush = -1;
              return Z_OK$3;
            }
          }
          put_byte(s, strm.adler & 255);
          put_byte(s, strm.adler >> 8 & 255);
          strm.adler = 0;
        }
        s.status = BUSY_STATE;
        flush_pending(strm);
        if (s.pending !== 0) {
          s.last_flush = -1;
          return Z_OK$3;
        }
      }
      if (strm.avail_in !== 0 || s.lookahead !== 0 || flush !== Z_NO_FLUSH$2 && s.status !== FINISH_STATE) {
        let bstate = s.level === 0 ? deflate_stored(s, flush) : s.strategy === Z_HUFFMAN_ONLY ? deflate_huff(s, flush) : s.strategy === Z_RLE ? deflate_rle(s, flush) : configuration_table[s.level].func(s, flush);
        if (bstate === BS_FINISH_STARTED || bstate === BS_FINISH_DONE) {
          s.status = FINISH_STATE;
        }
        if (bstate === BS_NEED_MORE || bstate === BS_FINISH_STARTED) {
          if (strm.avail_out === 0) {
            s.last_flush = -1;
          }
          return Z_OK$3;
        }
        if (bstate === BS_BLOCK_DONE) {
          if (flush === Z_PARTIAL_FLUSH) {
            _tr_align(s);
          } else if (flush !== Z_BLOCK$1) {
            _tr_stored_block(s, 0, 0, false);
            if (flush === Z_FULL_FLUSH$1) {
              zero(s.head);
              if (s.lookahead === 0) {
                s.strstart = 0;
                s.block_start = 0;
                s.insert = 0;
              }
            }
          }
          flush_pending(strm);
          if (strm.avail_out === 0) {
            s.last_flush = -1;
            return Z_OK$3;
          }
        }
      }
      if (flush !== Z_FINISH$3) {
        return Z_OK$3;
      }
      if (s.wrap <= 0) {
        return Z_STREAM_END$3;
      }
      if (s.wrap === 2) {
        put_byte(s, strm.adler & 255);
        put_byte(s, strm.adler >> 8 & 255);
        put_byte(s, strm.adler >> 16 & 255);
        put_byte(s, strm.adler >> 24 & 255);
        put_byte(s, strm.total_in & 255);
        put_byte(s, strm.total_in >> 8 & 255);
        put_byte(s, strm.total_in >> 16 & 255);
        put_byte(s, strm.total_in >> 24 & 255);
      } else {
        putShortMSB(s, strm.adler >>> 16);
        putShortMSB(s, strm.adler & 65535);
      }
      flush_pending(strm);
      if (s.wrap > 0) {
        s.wrap = -s.wrap;
      }
      return s.pending !== 0 ? Z_OK$3 : Z_STREAM_END$3;
    };
    deflateEnd = (strm) => {
      if (deflateStateCheck(strm)) {
        return Z_STREAM_ERROR$2;
      }
      const status = strm.state.status;
      strm.state = null;
      return status === BUSY_STATE ? err(strm, Z_DATA_ERROR$2) : Z_OK$3;
    };
    deflateSetDictionary = (strm, dictionary) => {
      let dictLength = dictionary.length;
      if (deflateStateCheck(strm)) {
        return Z_STREAM_ERROR$2;
      }
      const s = strm.state;
      const wrap = s.wrap;
      if (wrap === 2 || wrap === 1 && s.status !== INIT_STATE || s.lookahead) {
        return Z_STREAM_ERROR$2;
      }
      if (wrap === 1) {
        strm.adler = adler32_1(strm.adler, dictionary, dictLength, 0);
      }
      s.wrap = 0;
      if (dictLength >= s.w_size) {
        if (wrap === 0) {
          zero(s.head);
          s.strstart = 0;
          s.block_start = 0;
          s.insert = 0;
        }
        let tmpDict = new Uint8Array(s.w_size);
        tmpDict.set(dictionary.subarray(dictLength - s.w_size, dictLength), 0);
        dictionary = tmpDict;
        dictLength = s.w_size;
      }
      const avail = strm.avail_in;
      const next = strm.next_in;
      const input = strm.input;
      strm.avail_in = dictLength;
      strm.next_in = 0;
      strm.input = dictionary;
      fill_window(s);
      while (s.lookahead >= MIN_MATCH) {
        let str = s.strstart;
        let n = s.lookahead - (MIN_MATCH - 1);
        do {
          s.ins_h = HASH(s, s.ins_h, s.window[str + MIN_MATCH - 1]);
          s.prev[str & s.w_mask] = s.head[s.ins_h];
          s.head[s.ins_h] = str;
          str++;
        } while (--n);
        s.strstart = str;
        s.lookahead = MIN_MATCH - 1;
        fill_window(s);
      }
      s.strstart += s.lookahead;
      s.block_start = s.strstart;
      s.insert = s.lookahead;
      s.lookahead = 0;
      s.match_length = s.prev_length = MIN_MATCH - 1;
      s.match_available = 0;
      strm.next_in = next;
      strm.input = input;
      strm.avail_in = avail;
      s.wrap = wrap;
      return Z_OK$3;
    };
    deflateInit_1 = deflateInit;
    deflateInit2_1 = deflateInit2;
    deflateReset_1 = deflateReset;
    deflateResetKeep_1 = deflateResetKeep;
    deflateSetHeader_1 = deflateSetHeader;
    deflate_2$1 = deflate$2;
    deflateEnd_1 = deflateEnd;
    deflateSetDictionary_1 = deflateSetDictionary;
    deflateInfo = "pako deflate (from Nodeca project)";
    deflate_1$2 = {
      deflateInit: deflateInit_1,
      deflateInit2: deflateInit2_1,
      deflateReset: deflateReset_1,
      deflateResetKeep: deflateResetKeep_1,
      deflateSetHeader: deflateSetHeader_1,
      deflate: deflate_2$1,
      deflateEnd: deflateEnd_1,
      deflateSetDictionary: deflateSetDictionary_1,
      deflateInfo
    };
    _has = (obj, key) => {
      return Object.prototype.hasOwnProperty.call(obj, key);
    };
    assign = function(obj) {
      const sources = Array.prototype.slice.call(arguments, 1);
      while (sources.length) {
        const source = sources.shift();
        if (!source) {
          continue;
        }
        if (typeof source !== "object") {
          throw new TypeError(source + "must be non-object");
        }
        for (const p in source) {
          if (_has(source, p)) {
            obj[p] = source[p];
          }
        }
      }
      return obj;
    };
    flattenChunks = (chunks) => {
      let len = 0;
      for (let i = 0, l = chunks.length; i < l; i++) {
        len += chunks[i].length;
      }
      const result = new Uint8Array(len);
      for (let i = 0, pos = 0, l = chunks.length; i < l; i++) {
        let chunk = chunks[i];
        result.set(chunk, pos);
        pos += chunk.length;
      }
      return result;
    };
    common = {
      assign,
      flattenChunks
    };
    STR_APPLY_UIA_OK = true;
    try {
      String.fromCharCode.apply(null, new Uint8Array(1));
    } catch (__) {
      STR_APPLY_UIA_OK = false;
    }
    _utf8len = new Uint8Array(256);
    for (let q = 0; q < 256; q++) {
      _utf8len[q] = q >= 252 ? 6 : q >= 248 ? 5 : q >= 240 ? 4 : q >= 224 ? 3 : q >= 192 ? 2 : 1;
    }
    _utf8len[254] = _utf8len[254] = 1;
    string2buf = (str) => {
      if (typeof TextEncoder === "function" && TextEncoder.prototype.encode) {
        return new TextEncoder().encode(str);
      }
      let buf, c, c2, m_pos, i, str_len = str.length, buf_len = 0;
      for (m_pos = 0; m_pos < str_len; m_pos++) {
        c = str.charCodeAt(m_pos);
        if ((c & 64512) === 55296 && m_pos + 1 < str_len) {
          c2 = str.charCodeAt(m_pos + 1);
          if ((c2 & 64512) === 56320) {
            c = 65536 + (c - 55296 << 10) + (c2 - 56320);
            m_pos++;
          }
        }
        buf_len += c < 128 ? 1 : c < 2048 ? 2 : c < 65536 ? 3 : 4;
      }
      buf = new Uint8Array(buf_len);
      for (i = 0, m_pos = 0; i < buf_len; m_pos++) {
        c = str.charCodeAt(m_pos);
        if ((c & 64512) === 55296 && m_pos + 1 < str_len) {
          c2 = str.charCodeAt(m_pos + 1);
          if ((c2 & 64512) === 56320) {
            c = 65536 + (c - 55296 << 10) + (c2 - 56320);
            m_pos++;
          }
        }
        if (c < 128) {
          buf[i++] = c;
        } else if (c < 2048) {
          buf[i++] = 192 | c >>> 6;
          buf[i++] = 128 | c & 63;
        } else if (c < 65536) {
          buf[i++] = 224 | c >>> 12;
          buf[i++] = 128 | c >>> 6 & 63;
          buf[i++] = 128 | c & 63;
        } else {
          buf[i++] = 240 | c >>> 18;
          buf[i++] = 128 | c >>> 12 & 63;
          buf[i++] = 128 | c >>> 6 & 63;
          buf[i++] = 128 | c & 63;
        }
      }
      return buf;
    };
    buf2binstring = (buf, len) => {
      if (len < 65534) {
        if (buf.subarray && STR_APPLY_UIA_OK) {
          return String.fromCharCode.apply(null, buf.length === len ? buf : buf.subarray(0, len));
        }
      }
      let result = "";
      for (let i = 0; i < len; i++) {
        result += String.fromCharCode(buf[i]);
      }
      return result;
    };
    buf2string = (buf, max) => {
      const len = max || buf.length;
      if (typeof TextDecoder === "function" && TextDecoder.prototype.decode) {
        return new TextDecoder().decode(buf.subarray(0, max));
      }
      let i, out;
      const utf16buf = new Array(len * 2);
      for (out = 0, i = 0; i < len; ) {
        let c = buf[i++];
        if (c < 128) {
          utf16buf[out++] = c;
          continue;
        }
        let c_len = _utf8len[c];
        if (c_len > 4) {
          utf16buf[out++] = 65533;
          i += c_len - 1;
          continue;
        }
        c &= c_len === 2 ? 31 : c_len === 3 ? 15 : 7;
        while (c_len > 1 && i < len) {
          c = c << 6 | buf[i++] & 63;
          c_len--;
        }
        if (c_len > 1) {
          utf16buf[out++] = 65533;
          continue;
        }
        if (c < 65536) {
          utf16buf[out++] = c;
        } else {
          c -= 65536;
          utf16buf[out++] = 55296 | c >> 10 & 1023;
          utf16buf[out++] = 56320 | c & 1023;
        }
      }
      return buf2binstring(utf16buf, out);
    };
    utf8border = (buf, max) => {
      max = max || buf.length;
      if (max > buf.length) {
        max = buf.length;
      }
      let pos = max - 1;
      while (pos >= 0 && (buf[pos] & 192) === 128) {
        pos--;
      }
      if (pos < 0) {
        return max;
      }
      if (pos === 0) {
        return max;
      }
      return pos + _utf8len[buf[pos]] > max ? pos : max;
    };
    strings = {
      string2buf,
      buf2string,
      utf8border
    };
    zstream = ZStream;
    toString$1 = Object.prototype.toString;
    ({
      Z_NO_FLUSH: Z_NO_FLUSH$1,
      Z_SYNC_FLUSH,
      Z_FULL_FLUSH,
      Z_FINISH: Z_FINISH$2,
      Z_OK: Z_OK$2,
      Z_STREAM_END: Z_STREAM_END$2,
      Z_DEFAULT_COMPRESSION,
      Z_DEFAULT_STRATEGY,
      Z_DEFLATED: Z_DEFLATED$1
    } = constants$2);
    Deflate$1.prototype.push = function(data, flush_mode) {
      const strm = this.strm;
      const chunkSize = this.options.chunkSize;
      let status, _flush_mode;
      if (this.ended) {
        return false;
      }
      if (flush_mode === ~~flush_mode) _flush_mode = flush_mode;
      else _flush_mode = flush_mode === true ? Z_FINISH$2 : Z_NO_FLUSH$1;
      if (typeof data === "string") {
        strm.input = strings.string2buf(data);
      } else if (toString$1.call(data) === "[object ArrayBuffer]") {
        strm.input = new Uint8Array(data);
      } else {
        strm.input = data;
      }
      strm.next_in = 0;
      strm.avail_in = strm.input.length;
      for (; ; ) {
        if (strm.avail_out === 0) {
          strm.output = new Uint8Array(chunkSize);
          strm.next_out = 0;
          strm.avail_out = chunkSize;
        }
        if ((_flush_mode === Z_SYNC_FLUSH || _flush_mode === Z_FULL_FLUSH) && strm.avail_out <= 6) {
          this.onData(strm.output.subarray(0, strm.next_out));
          strm.avail_out = 0;
          continue;
        }
        status = deflate_1$2.deflate(strm, _flush_mode);
        if (status === Z_STREAM_END$2) {
          if (strm.next_out > 0) {
            this.onData(strm.output.subarray(0, strm.next_out));
          }
          status = deflate_1$2.deflateEnd(this.strm);
          this.onEnd(status);
          this.ended = true;
          return status === Z_OK$2;
        }
        if (strm.avail_out === 0) {
          this.onData(strm.output);
          continue;
        }
        if (_flush_mode > 0 && strm.next_out > 0) {
          this.onData(strm.output.subarray(0, strm.next_out));
          strm.avail_out = 0;
          continue;
        }
        if (strm.avail_in === 0) break;
      }
      return true;
    };
    Deflate$1.prototype.onData = function(chunk) {
      this.chunks.push(chunk);
    };
    Deflate$1.prototype.onEnd = function(status) {
      if (status === Z_OK$2) {
        this.result = common.flattenChunks(this.chunks);
      }
      this.chunks = [];
      this.err = status;
      this.msg = this.strm.msg;
    };
    Deflate_1$1 = Deflate$1;
    deflate_2 = deflate$1;
    deflateRaw_1$1 = deflateRaw$1;
    gzip_1$1 = gzip$1;
    constants$1 = constants$2;
    deflate_1$1 = {
      Deflate: Deflate_1$1,
      deflate: deflate_2,
      deflateRaw: deflateRaw_1$1,
      gzip: gzip_1$1,
      constants: constants$1
    };
    BAD$1 = 16209;
    TYPE$1 = 16191;
    inffast = function inflate_fast(strm, start) {
      let _in;
      let last;
      let _out;
      let beg;
      let end;
      let dmax;
      let wsize;
      let whave;
      let wnext;
      let s_window;
      let hold;
      let bits;
      let lcode;
      let dcode;
      let lmask;
      let dmask;
      let here;
      let op;
      let len;
      let dist;
      let from;
      let from_source;
      let input, output;
      const state2 = strm.state;
      _in = strm.next_in;
      input = strm.input;
      last = _in + (strm.avail_in - 5);
      _out = strm.next_out;
      output = strm.output;
      beg = _out - (start - strm.avail_out);
      end = _out + (strm.avail_out - 257);
      dmax = state2.dmax;
      wsize = state2.wsize;
      whave = state2.whave;
      wnext = state2.wnext;
      s_window = state2.window;
      hold = state2.hold;
      bits = state2.bits;
      lcode = state2.lencode;
      dcode = state2.distcode;
      lmask = (1 << state2.lenbits) - 1;
      dmask = (1 << state2.distbits) - 1;
      top:
        do {
          if (bits < 15) {
            hold += input[_in++] << bits;
            bits += 8;
            hold += input[_in++] << bits;
            bits += 8;
          }
          here = lcode[hold & lmask];
          dolen:
            for (; ; ) {
              op = here >>> 24;
              hold >>>= op;
              bits -= op;
              op = here >>> 16 & 255;
              if (op === 0) {
                output[_out++] = here & 65535;
              } else if (op & 16) {
                len = here & 65535;
                op &= 15;
                if (op) {
                  if (bits < op) {
                    hold += input[_in++] << bits;
                    bits += 8;
                  }
                  len += hold & (1 << op) - 1;
                  hold >>>= op;
                  bits -= op;
                }
                if (bits < 15) {
                  hold += input[_in++] << bits;
                  bits += 8;
                  hold += input[_in++] << bits;
                  bits += 8;
                }
                here = dcode[hold & dmask];
                dodist:
                  for (; ; ) {
                    op = here >>> 24;
                    hold >>>= op;
                    bits -= op;
                    op = here >>> 16 & 255;
                    if (op & 16) {
                      dist = here & 65535;
                      op &= 15;
                      if (bits < op) {
                        hold += input[_in++] << bits;
                        bits += 8;
                        if (bits < op) {
                          hold += input[_in++] << bits;
                          bits += 8;
                        }
                      }
                      dist += hold & (1 << op) - 1;
                      if (dist > dmax) {
                        strm.msg = "invalid distance too far back";
                        state2.mode = BAD$1;
                        break top;
                      }
                      hold >>>= op;
                      bits -= op;
                      op = _out - beg;
                      if (dist > op) {
                        op = dist - op;
                        if (op > whave) {
                          if (state2.sane) {
                            strm.msg = "invalid distance too far back";
                            state2.mode = BAD$1;
                            break top;
                          }
                        }
                        from = 0;
                        from_source = s_window;
                        if (wnext === 0) {
                          from += wsize - op;
                          if (op < len) {
                            len -= op;
                            do {
                              output[_out++] = s_window[from++];
                            } while (--op);
                            from = _out - dist;
                            from_source = output;
                          }
                        } else if (wnext < op) {
                          from += wsize + wnext - op;
                          op -= wnext;
                          if (op < len) {
                            len -= op;
                            do {
                              output[_out++] = s_window[from++];
                            } while (--op);
                            from = 0;
                            if (wnext < len) {
                              op = wnext;
                              len -= op;
                              do {
                                output[_out++] = s_window[from++];
                              } while (--op);
                              from = _out - dist;
                              from_source = output;
                            }
                          }
                        } else {
                          from += wnext - op;
                          if (op < len) {
                            len -= op;
                            do {
                              output[_out++] = s_window[from++];
                            } while (--op);
                            from = _out - dist;
                            from_source = output;
                          }
                        }
                        while (len > 2) {
                          output[_out++] = from_source[from++];
                          output[_out++] = from_source[from++];
                          output[_out++] = from_source[from++];
                          len -= 3;
                        }
                        if (len) {
                          output[_out++] = from_source[from++];
                          if (len > 1) {
                            output[_out++] = from_source[from++];
                          }
                        }
                      } else {
                        from = _out - dist;
                        do {
                          output[_out++] = output[from++];
                          output[_out++] = output[from++];
                          output[_out++] = output[from++];
                          len -= 3;
                        } while (len > 2);
                        if (len) {
                          output[_out++] = output[from++];
                          if (len > 1) {
                            output[_out++] = output[from++];
                          }
                        }
                      }
                    } else if ((op & 64) === 0) {
                      here = dcode[(here & 65535) + (hold & (1 << op) - 1)];
                      continue dodist;
                    } else {
                      strm.msg = "invalid distance code";
                      state2.mode = BAD$1;
                      break top;
                    }
                    break;
                  }
              } else if ((op & 64) === 0) {
                here = lcode[(here & 65535) + (hold & (1 << op) - 1)];
                continue dolen;
              } else if (op & 32) {
                state2.mode = TYPE$1;
                break top;
              } else {
                strm.msg = "invalid literal/length code";
                state2.mode = BAD$1;
                break top;
              }
              break;
            }
        } while (_in < last && _out < end);
      len = bits >> 3;
      _in -= len;
      bits -= len << 3;
      hold &= (1 << bits) - 1;
      strm.next_in = _in;
      strm.next_out = _out;
      strm.avail_in = _in < last ? 5 + (last - _in) : 5 - (_in - last);
      strm.avail_out = _out < end ? 257 + (end - _out) : 257 - (_out - end);
      state2.hold = hold;
      state2.bits = bits;
      return;
    };
    MAXBITS = 15;
    ENOUGH_LENS$1 = 852;
    ENOUGH_DISTS$1 = 592;
    CODES$1 = 0;
    LENS$1 = 1;
    DISTS$1 = 2;
    lbase = new Uint16Array([
      /* Length codes 257..285 base */
      3,
      4,
      5,
      6,
      7,
      8,
      9,
      10,
      11,
      13,
      15,
      17,
      19,
      23,
      27,
      31,
      35,
      43,
      51,
      59,
      67,
      83,
      99,
      115,
      131,
      163,
      195,
      227,
      258,
      0,
      0
    ]);
    lext = new Uint8Array([
      /* Length codes 257..285 extra */
      16,
      16,
      16,
      16,
      16,
      16,
      16,
      16,
      17,
      17,
      17,
      17,
      18,
      18,
      18,
      18,
      19,
      19,
      19,
      19,
      20,
      20,
      20,
      20,
      21,
      21,
      21,
      21,
      16,
      72,
      78
    ]);
    dbase = new Uint16Array([
      /* Distance codes 0..29 base */
      1,
      2,
      3,
      4,
      5,
      7,
      9,
      13,
      17,
      25,
      33,
      49,
      65,
      97,
      129,
      193,
      257,
      385,
      513,
      769,
      1025,
      1537,
      2049,
      3073,
      4097,
      6145,
      8193,
      12289,
      16385,
      24577,
      0,
      0
    ]);
    dext = new Uint8Array([
      /* Distance codes 0..29 extra */
      16,
      16,
      16,
      16,
      17,
      17,
      18,
      18,
      19,
      19,
      20,
      20,
      21,
      21,
      22,
      22,
      23,
      23,
      24,
      24,
      25,
      25,
      26,
      26,
      27,
      27,
      28,
      28,
      29,
      29,
      64,
      64
    ]);
    inflate_table = (type, lens, lens_index, codes, table, table_index, work, opts) => {
      const bits = opts.bits;
      let len = 0;
      let sym = 0;
      let min = 0, max = 0;
      let root = 0;
      let curr = 0;
      let drop = 0;
      let left = 0;
      let used = 0;
      let huff = 0;
      let incr;
      let fill;
      let low;
      let mask;
      let next;
      let base = null;
      let match;
      const count = new Uint16Array(MAXBITS + 1);
      const offs = new Uint16Array(MAXBITS + 1);
      let extra = null;
      let here_bits, here_op, here_val;
      for (len = 0; len <= MAXBITS; len++) {
        count[len] = 0;
      }
      for (sym = 0; sym < codes; sym++) {
        count[lens[lens_index + sym]]++;
      }
      root = bits;
      for (max = MAXBITS; max >= 1; max--) {
        if (count[max] !== 0) {
          break;
        }
      }
      if (root > max) {
        root = max;
      }
      if (max === 0) {
        table[table_index++] = 1 << 24 | 64 << 16 | 0;
        table[table_index++] = 1 << 24 | 64 << 16 | 0;
        opts.bits = 1;
        return 0;
      }
      for (min = 1; min < max; min++) {
        if (count[min] !== 0) {
          break;
        }
      }
      if (root < min) {
        root = min;
      }
      left = 1;
      for (len = 1; len <= MAXBITS; len++) {
        left <<= 1;
        left -= count[len];
        if (left < 0) {
          return -1;
        }
      }
      if (left > 0 && (type === CODES$1 || max !== 1)) {
        return -1;
      }
      offs[1] = 0;
      for (len = 1; len < MAXBITS; len++) {
        offs[len + 1] = offs[len] + count[len];
      }
      for (sym = 0; sym < codes; sym++) {
        if (lens[lens_index + sym] !== 0) {
          work[offs[lens[lens_index + sym]]++] = sym;
        }
      }
      if (type === CODES$1) {
        base = extra = work;
        match = 20;
      } else if (type === LENS$1) {
        base = lbase;
        extra = lext;
        match = 257;
      } else {
        base = dbase;
        extra = dext;
        match = 0;
      }
      huff = 0;
      sym = 0;
      len = min;
      next = table_index;
      curr = root;
      drop = 0;
      low = -1;
      used = 1 << root;
      mask = used - 1;
      if (type === LENS$1 && used > ENOUGH_LENS$1 || type === DISTS$1 && used > ENOUGH_DISTS$1) {
        return 1;
      }
      for (; ; ) {
        here_bits = len - drop;
        if (work[sym] + 1 < match) {
          here_op = 0;
          here_val = work[sym];
        } else if (work[sym] >= match) {
          here_op = extra[work[sym] - match];
          here_val = base[work[sym] - match];
        } else {
          here_op = 32 + 64;
          here_val = 0;
        }
        incr = 1 << len - drop;
        fill = 1 << curr;
        min = fill;
        do {
          fill -= incr;
          table[next + (huff >> drop) + fill] = here_bits << 24 | here_op << 16 | here_val | 0;
        } while (fill !== 0);
        incr = 1 << len - 1;
        while (huff & incr) {
          incr >>= 1;
        }
        if (incr !== 0) {
          huff &= incr - 1;
          huff += incr;
        } else {
          huff = 0;
        }
        sym++;
        if (--count[len] === 0) {
          if (len === max) {
            break;
          }
          len = lens[lens_index + work[sym]];
        }
        if (len > root && (huff & mask) !== low) {
          if (drop === 0) {
            drop = root;
          }
          next += min;
          curr = len - drop;
          left = 1 << curr;
          while (curr + drop < max) {
            left -= count[curr + drop];
            if (left <= 0) {
              break;
            }
            curr++;
            left <<= 1;
          }
          used += 1 << curr;
          if (type === LENS$1 && used > ENOUGH_LENS$1 || type === DISTS$1 && used > ENOUGH_DISTS$1) {
            return 1;
          }
          low = huff & mask;
          table[low] = root << 24 | curr << 16 | next - table_index | 0;
        }
      }
      if (huff !== 0) {
        table[next + huff] = len - drop << 24 | 64 << 16 | 0;
      }
      opts.bits = root;
      return 0;
    };
    inftrees = inflate_table;
    CODES = 0;
    LENS = 1;
    DISTS = 2;
    ({
      Z_FINISH: Z_FINISH$1,
      Z_BLOCK,
      Z_TREES,
      Z_OK: Z_OK$1,
      Z_STREAM_END: Z_STREAM_END$1,
      Z_NEED_DICT: Z_NEED_DICT$1,
      Z_STREAM_ERROR: Z_STREAM_ERROR$1,
      Z_DATA_ERROR: Z_DATA_ERROR$1,
      Z_MEM_ERROR: Z_MEM_ERROR$1,
      Z_BUF_ERROR,
      Z_DEFLATED
    } = constants$2);
    HEAD = 16180;
    FLAGS = 16181;
    TIME = 16182;
    OS = 16183;
    EXLEN = 16184;
    EXTRA = 16185;
    NAME = 16186;
    COMMENT = 16187;
    HCRC = 16188;
    DICTID = 16189;
    DICT = 16190;
    TYPE = 16191;
    TYPEDO = 16192;
    STORED = 16193;
    COPY_ = 16194;
    COPY = 16195;
    TABLE = 16196;
    LENLENS = 16197;
    CODELENS = 16198;
    LEN_ = 16199;
    LEN = 16200;
    LENEXT = 16201;
    DIST = 16202;
    DISTEXT = 16203;
    MATCH = 16204;
    LIT = 16205;
    CHECK = 16206;
    LENGTH = 16207;
    DONE = 16208;
    BAD = 16209;
    MEM = 16210;
    SYNC = 16211;
    ENOUGH_LENS = 852;
    ENOUGH_DISTS = 592;
    MAX_WBITS = 15;
    DEF_WBITS = MAX_WBITS;
    zswap32 = (q) => {
      return (q >>> 24 & 255) + (q >>> 8 & 65280) + ((q & 65280) << 8) + ((q & 255) << 24);
    };
    inflateStateCheck = (strm) => {
      if (!strm) {
        return 1;
      }
      const state2 = strm.state;
      if (!state2 || state2.strm !== strm || state2.mode < HEAD || state2.mode > SYNC) {
        return 1;
      }
      return 0;
    };
    inflateResetKeep = (strm) => {
      if (inflateStateCheck(strm)) {
        return Z_STREAM_ERROR$1;
      }
      const state2 = strm.state;
      strm.total_in = strm.total_out = state2.total = 0;
      strm.msg = "";
      if (state2.wrap) {
        strm.adler = state2.wrap & 1;
      }
      state2.mode = HEAD;
      state2.last = 0;
      state2.havedict = 0;
      state2.flags = -1;
      state2.dmax = 32768;
      state2.head = null;
      state2.hold = 0;
      state2.bits = 0;
      state2.lencode = state2.lendyn = new Int32Array(ENOUGH_LENS);
      state2.distcode = state2.distdyn = new Int32Array(ENOUGH_DISTS);
      state2.sane = 1;
      state2.back = -1;
      return Z_OK$1;
    };
    inflateReset = (strm) => {
      if (inflateStateCheck(strm)) {
        return Z_STREAM_ERROR$1;
      }
      const state2 = strm.state;
      state2.wsize = 0;
      state2.whave = 0;
      state2.wnext = 0;
      return inflateResetKeep(strm);
    };
    inflateReset2 = (strm, windowBits) => {
      let wrap;
      if (inflateStateCheck(strm)) {
        return Z_STREAM_ERROR$1;
      }
      const state2 = strm.state;
      if (windowBits < 0) {
        wrap = 0;
        windowBits = -windowBits;
      } else {
        wrap = (windowBits >> 4) + 5;
        if (windowBits < 48) {
          windowBits &= 15;
        }
      }
      if (windowBits && (windowBits < 8 || windowBits > 15)) {
        return Z_STREAM_ERROR$1;
      }
      if (state2.window !== null && state2.wbits !== windowBits) {
        state2.window = null;
      }
      state2.wrap = wrap;
      state2.wbits = windowBits;
      return inflateReset(strm);
    };
    inflateInit2 = (strm, windowBits) => {
      if (!strm) {
        return Z_STREAM_ERROR$1;
      }
      const state2 = new InflateState();
      strm.state = state2;
      state2.strm = strm;
      state2.window = null;
      state2.mode = HEAD;
      const ret = inflateReset2(strm, windowBits);
      if (ret !== Z_OK$1) {
        strm.state = null;
      }
      return ret;
    };
    inflateInit = (strm) => {
      return inflateInit2(strm, DEF_WBITS);
    };
    virgin = true;
    fixedtables = (state2) => {
      if (virgin) {
        lenfix = new Int32Array(512);
        distfix = new Int32Array(32);
        let sym = 0;
        while (sym < 144) {
          state2.lens[sym++] = 8;
        }
        while (sym < 256) {
          state2.lens[sym++] = 9;
        }
        while (sym < 280) {
          state2.lens[sym++] = 7;
        }
        while (sym < 288) {
          state2.lens[sym++] = 8;
        }
        inftrees(LENS, state2.lens, 0, 288, lenfix, 0, state2.work, { bits: 9 });
        sym = 0;
        while (sym < 32) {
          state2.lens[sym++] = 5;
        }
        inftrees(DISTS, state2.lens, 0, 32, distfix, 0, state2.work, { bits: 5 });
        virgin = false;
      }
      state2.lencode = lenfix;
      state2.lenbits = 9;
      state2.distcode = distfix;
      state2.distbits = 5;
    };
    updatewindow = (strm, src, end, copy) => {
      let dist;
      const state2 = strm.state;
      if (state2.window === null) {
        state2.wsize = 1 << state2.wbits;
        state2.wnext = 0;
        state2.whave = 0;
        state2.window = new Uint8Array(state2.wsize);
      }
      if (copy >= state2.wsize) {
        state2.window.set(src.subarray(end - state2.wsize, end), 0);
        state2.wnext = 0;
        state2.whave = state2.wsize;
      } else {
        dist = state2.wsize - state2.wnext;
        if (dist > copy) {
          dist = copy;
        }
        state2.window.set(src.subarray(end - copy, end - copy + dist), state2.wnext);
        copy -= dist;
        if (copy) {
          state2.window.set(src.subarray(end - copy, end), 0);
          state2.wnext = copy;
          state2.whave = state2.wsize;
        } else {
          state2.wnext += dist;
          if (state2.wnext === state2.wsize) {
            state2.wnext = 0;
          }
          if (state2.whave < state2.wsize) {
            state2.whave += dist;
          }
        }
      }
      return 0;
    };
    inflate$2 = (strm, flush) => {
      let state2;
      let input, output;
      let next;
      let put;
      let have, left;
      let hold;
      let bits;
      let _in, _out;
      let copy;
      let from;
      let from_source;
      let here = 0;
      let here_bits, here_op, here_val;
      let last_bits, last_op, last_val;
      let len;
      let ret;
      const hbuf = new Uint8Array(4);
      let opts;
      let n;
      const order = (
        /* permutation of code lengths */
        new Uint8Array([16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15])
      );
      if (inflateStateCheck(strm) || !strm.output || !strm.input && strm.avail_in !== 0) {
        return Z_STREAM_ERROR$1;
      }
      state2 = strm.state;
      if (state2.mode === TYPE) {
        state2.mode = TYPEDO;
      }
      put = strm.next_out;
      output = strm.output;
      left = strm.avail_out;
      next = strm.next_in;
      input = strm.input;
      have = strm.avail_in;
      hold = state2.hold;
      bits = state2.bits;
      _in = have;
      _out = left;
      ret = Z_OK$1;
      inf_leave:
        for (; ; ) {
          switch (state2.mode) {
            case HEAD:
              if (state2.wrap === 0) {
                state2.mode = TYPEDO;
                break;
              }
              while (bits < 16) {
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              if (state2.wrap & 2 && hold === 35615) {
                if (state2.wbits === 0) {
                  state2.wbits = 15;
                }
                state2.check = 0;
                hbuf[0] = hold & 255;
                hbuf[1] = hold >>> 8 & 255;
                state2.check = crc32_1(state2.check, hbuf, 2, 0);
                hold = 0;
                bits = 0;
                state2.mode = FLAGS;
                break;
              }
              if (state2.head) {
                state2.head.done = false;
              }
              if (!(state2.wrap & 1) || /* check if zlib header allowed */
              (((hold & 255) << 8) + (hold >> 8)) % 31) {
                strm.msg = "incorrect header check";
                state2.mode = BAD;
                break;
              }
              if ((hold & 15) !== Z_DEFLATED) {
                strm.msg = "unknown compression method";
                state2.mode = BAD;
                break;
              }
              hold >>>= 4;
              bits -= 4;
              len = (hold & 15) + 8;
              if (state2.wbits === 0) {
                state2.wbits = len;
              }
              if (len > 15 || len > state2.wbits) {
                strm.msg = "invalid window size";
                state2.mode = BAD;
                break;
              }
              state2.dmax = 1 << state2.wbits;
              state2.flags = 0;
              strm.adler = state2.check = 1;
              state2.mode = hold & 512 ? DICTID : TYPE;
              hold = 0;
              bits = 0;
              break;
            case FLAGS:
              while (bits < 16) {
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              state2.flags = hold;
              if ((state2.flags & 255) !== Z_DEFLATED) {
                strm.msg = "unknown compression method";
                state2.mode = BAD;
                break;
              }
              if (state2.flags & 57344) {
                strm.msg = "unknown header flags set";
                state2.mode = BAD;
                break;
              }
              if (state2.head) {
                state2.head.text = hold >> 8 & 1;
              }
              if (state2.flags & 512 && state2.wrap & 4) {
                hbuf[0] = hold & 255;
                hbuf[1] = hold >>> 8 & 255;
                state2.check = crc32_1(state2.check, hbuf, 2, 0);
              }
              hold = 0;
              bits = 0;
              state2.mode = TIME;
            /* falls through */
            case TIME:
              while (bits < 32) {
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              if (state2.head) {
                state2.head.time = hold;
              }
              if (state2.flags & 512 && state2.wrap & 4) {
                hbuf[0] = hold & 255;
                hbuf[1] = hold >>> 8 & 255;
                hbuf[2] = hold >>> 16 & 255;
                hbuf[3] = hold >>> 24 & 255;
                state2.check = crc32_1(state2.check, hbuf, 4, 0);
              }
              hold = 0;
              bits = 0;
              state2.mode = OS;
            /* falls through */
            case OS:
              while (bits < 16) {
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              if (state2.head) {
                state2.head.xflags = hold & 255;
                state2.head.os = hold >> 8;
              }
              if (state2.flags & 512 && state2.wrap & 4) {
                hbuf[0] = hold & 255;
                hbuf[1] = hold >>> 8 & 255;
                state2.check = crc32_1(state2.check, hbuf, 2, 0);
              }
              hold = 0;
              bits = 0;
              state2.mode = EXLEN;
            /* falls through */
            case EXLEN:
              if (state2.flags & 1024) {
                while (bits < 16) {
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                state2.length = hold;
                if (state2.head) {
                  state2.head.extra_len = hold;
                }
                if (state2.flags & 512 && state2.wrap & 4) {
                  hbuf[0] = hold & 255;
                  hbuf[1] = hold >>> 8 & 255;
                  state2.check = crc32_1(state2.check, hbuf, 2, 0);
                }
                hold = 0;
                bits = 0;
              } else if (state2.head) {
                state2.head.extra = null;
              }
              state2.mode = EXTRA;
            /* falls through */
            case EXTRA:
              if (state2.flags & 1024) {
                copy = state2.length;
                if (copy > have) {
                  copy = have;
                }
                if (copy) {
                  if (state2.head) {
                    len = state2.head.extra_len - state2.length;
                    if (!state2.head.extra) {
                      state2.head.extra = new Uint8Array(state2.head.extra_len);
                    }
                    state2.head.extra.set(
                      input.subarray(
                        next,
                        // extra field is limited to 65536 bytes
                        // - no need for additional size check
                        next + copy
                      ),
                      /*len + copy > state.head.extra_max - len ? state.head.extra_max : copy,*/
                      len
                    );
                  }
                  if (state2.flags & 512 && state2.wrap & 4) {
                    state2.check = crc32_1(state2.check, input, copy, next);
                  }
                  have -= copy;
                  next += copy;
                  state2.length -= copy;
                }
                if (state2.length) {
                  break inf_leave;
                }
              }
              state2.length = 0;
              state2.mode = NAME;
            /* falls through */
            case NAME:
              if (state2.flags & 2048) {
                if (have === 0) {
                  break inf_leave;
                }
                copy = 0;
                do {
                  len = input[next + copy++];
                  if (state2.head && len && state2.length < 65536) {
                    state2.head.name += String.fromCharCode(len);
                  }
                } while (len && copy < have);
                if (state2.flags & 512 && state2.wrap & 4) {
                  state2.check = crc32_1(state2.check, input, copy, next);
                }
                have -= copy;
                next += copy;
                if (len) {
                  break inf_leave;
                }
              } else if (state2.head) {
                state2.head.name = null;
              }
              state2.length = 0;
              state2.mode = COMMENT;
            /* falls through */
            case COMMENT:
              if (state2.flags & 4096) {
                if (have === 0) {
                  break inf_leave;
                }
                copy = 0;
                do {
                  len = input[next + copy++];
                  if (state2.head && len && state2.length < 65536) {
                    state2.head.comment += String.fromCharCode(len);
                  }
                } while (len && copy < have);
                if (state2.flags & 512 && state2.wrap & 4) {
                  state2.check = crc32_1(state2.check, input, copy, next);
                }
                have -= copy;
                next += copy;
                if (len) {
                  break inf_leave;
                }
              } else if (state2.head) {
                state2.head.comment = null;
              }
              state2.mode = HCRC;
            /* falls through */
            case HCRC:
              if (state2.flags & 512) {
                while (bits < 16) {
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                if (state2.wrap & 4 && hold !== (state2.check & 65535)) {
                  strm.msg = "header crc mismatch";
                  state2.mode = BAD;
                  break;
                }
                hold = 0;
                bits = 0;
              }
              if (state2.head) {
                state2.head.hcrc = state2.flags >> 9 & 1;
                state2.head.done = true;
              }
              strm.adler = state2.check = 0;
              state2.mode = TYPE;
              break;
            case DICTID:
              while (bits < 32) {
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              strm.adler = state2.check = zswap32(hold);
              hold = 0;
              bits = 0;
              state2.mode = DICT;
            /* falls through */
            case DICT:
              if (state2.havedict === 0) {
                strm.next_out = put;
                strm.avail_out = left;
                strm.next_in = next;
                strm.avail_in = have;
                state2.hold = hold;
                state2.bits = bits;
                return Z_NEED_DICT$1;
              }
              strm.adler = state2.check = 1;
              state2.mode = TYPE;
            /* falls through */
            case TYPE:
              if (flush === Z_BLOCK || flush === Z_TREES) {
                break inf_leave;
              }
            /* falls through */
            case TYPEDO:
              if (state2.last) {
                hold >>>= bits & 7;
                bits -= bits & 7;
                state2.mode = CHECK;
                break;
              }
              while (bits < 3) {
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              state2.last = hold & 1;
              hold >>>= 1;
              bits -= 1;
              switch (hold & 3) {
                case 0:
                  state2.mode = STORED;
                  break;
                case 1:
                  fixedtables(state2);
                  state2.mode = LEN_;
                  if (flush === Z_TREES) {
                    hold >>>= 2;
                    bits -= 2;
                    break inf_leave;
                  }
                  break;
                case 2:
                  state2.mode = TABLE;
                  break;
                case 3:
                  strm.msg = "invalid block type";
                  state2.mode = BAD;
              }
              hold >>>= 2;
              bits -= 2;
              break;
            case STORED:
              hold >>>= bits & 7;
              bits -= bits & 7;
              while (bits < 32) {
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              if ((hold & 65535) !== (hold >>> 16 ^ 65535)) {
                strm.msg = "invalid stored block lengths";
                state2.mode = BAD;
                break;
              }
              state2.length = hold & 65535;
              hold = 0;
              bits = 0;
              state2.mode = COPY_;
              if (flush === Z_TREES) {
                break inf_leave;
              }
            /* falls through */
            case COPY_:
              state2.mode = COPY;
            /* falls through */
            case COPY:
              copy = state2.length;
              if (copy) {
                if (copy > have) {
                  copy = have;
                }
                if (copy > left) {
                  copy = left;
                }
                if (copy === 0) {
                  break inf_leave;
                }
                output.set(input.subarray(next, next + copy), put);
                have -= copy;
                next += copy;
                left -= copy;
                put += copy;
                state2.length -= copy;
                break;
              }
              state2.mode = TYPE;
              break;
            case TABLE:
              while (bits < 14) {
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              state2.nlen = (hold & 31) + 257;
              hold >>>= 5;
              bits -= 5;
              state2.ndist = (hold & 31) + 1;
              hold >>>= 5;
              bits -= 5;
              state2.ncode = (hold & 15) + 4;
              hold >>>= 4;
              bits -= 4;
              if (state2.nlen > 286 || state2.ndist > 30) {
                strm.msg = "too many length or distance symbols";
                state2.mode = BAD;
                break;
              }
              state2.have = 0;
              state2.mode = LENLENS;
            /* falls through */
            case LENLENS:
              while (state2.have < state2.ncode) {
                while (bits < 3) {
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                state2.lens[order[state2.have++]] = hold & 7;
                hold >>>= 3;
                bits -= 3;
              }
              while (state2.have < 19) {
                state2.lens[order[state2.have++]] = 0;
              }
              state2.lencode = state2.lendyn;
              state2.lenbits = 7;
              opts = { bits: state2.lenbits };
              ret = inftrees(CODES, state2.lens, 0, 19, state2.lencode, 0, state2.work, opts);
              state2.lenbits = opts.bits;
              if (ret) {
                strm.msg = "invalid code lengths set";
                state2.mode = BAD;
                break;
              }
              state2.have = 0;
              state2.mode = CODELENS;
            /* falls through */
            case CODELENS:
              while (state2.have < state2.nlen + state2.ndist) {
                for (; ; ) {
                  here = state2.lencode[hold & (1 << state2.lenbits) - 1];
                  here_bits = here >>> 24;
                  here_op = here >>> 16 & 255;
                  here_val = here & 65535;
                  if (here_bits <= bits) {
                    break;
                  }
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                if (here_val < 16) {
                  hold >>>= here_bits;
                  bits -= here_bits;
                  state2.lens[state2.have++] = here_val;
                } else {
                  if (here_val === 16) {
                    n = here_bits + 2;
                    while (bits < n) {
                      if (have === 0) {
                        break inf_leave;
                      }
                      have--;
                      hold += input[next++] << bits;
                      bits += 8;
                    }
                    hold >>>= here_bits;
                    bits -= here_bits;
                    if (state2.have === 0) {
                      strm.msg = "invalid bit length repeat";
                      state2.mode = BAD;
                      break;
                    }
                    len = state2.lens[state2.have - 1];
                    copy = 3 + (hold & 3);
                    hold >>>= 2;
                    bits -= 2;
                  } else if (here_val === 17) {
                    n = here_bits + 3;
                    while (bits < n) {
                      if (have === 0) {
                        break inf_leave;
                      }
                      have--;
                      hold += input[next++] << bits;
                      bits += 8;
                    }
                    hold >>>= here_bits;
                    bits -= here_bits;
                    len = 0;
                    copy = 3 + (hold & 7);
                    hold >>>= 3;
                    bits -= 3;
                  } else {
                    n = here_bits + 7;
                    while (bits < n) {
                      if (have === 0) {
                        break inf_leave;
                      }
                      have--;
                      hold += input[next++] << bits;
                      bits += 8;
                    }
                    hold >>>= here_bits;
                    bits -= here_bits;
                    len = 0;
                    copy = 11 + (hold & 127);
                    hold >>>= 7;
                    bits -= 7;
                  }
                  if (state2.have + copy > state2.nlen + state2.ndist) {
                    strm.msg = "invalid bit length repeat";
                    state2.mode = BAD;
                    break;
                  }
                  while (copy--) {
                    state2.lens[state2.have++] = len;
                  }
                }
              }
              if (state2.mode === BAD) {
                break;
              }
              if (state2.lens[256] === 0) {
                strm.msg = "invalid code -- missing end-of-block";
                state2.mode = BAD;
                break;
              }
              state2.lenbits = 9;
              opts = { bits: state2.lenbits };
              ret = inftrees(LENS, state2.lens, 0, state2.nlen, state2.lencode, 0, state2.work, opts);
              state2.lenbits = opts.bits;
              if (ret) {
                strm.msg = "invalid literal/lengths set";
                state2.mode = BAD;
                break;
              }
              state2.distbits = 6;
              state2.distcode = state2.distdyn;
              opts = { bits: state2.distbits };
              ret = inftrees(DISTS, state2.lens, state2.nlen, state2.ndist, state2.distcode, 0, state2.work, opts);
              state2.distbits = opts.bits;
              if (ret) {
                strm.msg = "invalid distances set";
                state2.mode = BAD;
                break;
              }
              state2.mode = LEN_;
              if (flush === Z_TREES) {
                break inf_leave;
              }
            /* falls through */
            case LEN_:
              state2.mode = LEN;
            /* falls through */
            case LEN:
              if (have >= 6 && left >= 258) {
                strm.next_out = put;
                strm.avail_out = left;
                strm.next_in = next;
                strm.avail_in = have;
                state2.hold = hold;
                state2.bits = bits;
                inffast(strm, _out);
                put = strm.next_out;
                output = strm.output;
                left = strm.avail_out;
                next = strm.next_in;
                input = strm.input;
                have = strm.avail_in;
                hold = state2.hold;
                bits = state2.bits;
                if (state2.mode === TYPE) {
                  state2.back = -1;
                }
                break;
              }
              state2.back = 0;
              for (; ; ) {
                here = state2.lencode[hold & (1 << state2.lenbits) - 1];
                here_bits = here >>> 24;
                here_op = here >>> 16 & 255;
                here_val = here & 65535;
                if (here_bits <= bits) {
                  break;
                }
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              if (here_op && (here_op & 240) === 0) {
                last_bits = here_bits;
                last_op = here_op;
                last_val = here_val;
                for (; ; ) {
                  here = state2.lencode[last_val + ((hold & (1 << last_bits + last_op) - 1) >> last_bits)];
                  here_bits = here >>> 24;
                  here_op = here >>> 16 & 255;
                  here_val = here & 65535;
                  if (last_bits + here_bits <= bits) {
                    break;
                  }
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                hold >>>= last_bits;
                bits -= last_bits;
                state2.back += last_bits;
              }
              hold >>>= here_bits;
              bits -= here_bits;
              state2.back += here_bits;
              state2.length = here_val;
              if (here_op === 0) {
                state2.mode = LIT;
                break;
              }
              if (here_op & 32) {
                state2.back = -1;
                state2.mode = TYPE;
                break;
              }
              if (here_op & 64) {
                strm.msg = "invalid literal/length code";
                state2.mode = BAD;
                break;
              }
              state2.extra = here_op & 15;
              state2.mode = LENEXT;
            /* falls through */
            case LENEXT:
              if (state2.extra) {
                n = state2.extra;
                while (bits < n) {
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                state2.length += hold & (1 << state2.extra) - 1;
                hold >>>= state2.extra;
                bits -= state2.extra;
                state2.back += state2.extra;
              }
              state2.was = state2.length;
              state2.mode = DIST;
            /* falls through */
            case DIST:
              for (; ; ) {
                here = state2.distcode[hold & (1 << state2.distbits) - 1];
                here_bits = here >>> 24;
                here_op = here >>> 16 & 255;
                here_val = here & 65535;
                if (here_bits <= bits) {
                  break;
                }
                if (have === 0) {
                  break inf_leave;
                }
                have--;
                hold += input[next++] << bits;
                bits += 8;
              }
              if ((here_op & 240) === 0) {
                last_bits = here_bits;
                last_op = here_op;
                last_val = here_val;
                for (; ; ) {
                  here = state2.distcode[last_val + ((hold & (1 << last_bits + last_op) - 1) >> last_bits)];
                  here_bits = here >>> 24;
                  here_op = here >>> 16 & 255;
                  here_val = here & 65535;
                  if (last_bits + here_bits <= bits) {
                    break;
                  }
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                hold >>>= last_bits;
                bits -= last_bits;
                state2.back += last_bits;
              }
              hold >>>= here_bits;
              bits -= here_bits;
              state2.back += here_bits;
              if (here_op & 64) {
                strm.msg = "invalid distance code";
                state2.mode = BAD;
                break;
              }
              state2.offset = here_val;
              state2.extra = here_op & 15;
              state2.mode = DISTEXT;
            /* falls through */
            case DISTEXT:
              if (state2.extra) {
                n = state2.extra;
                while (bits < n) {
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                state2.offset += hold & (1 << state2.extra) - 1;
                hold >>>= state2.extra;
                bits -= state2.extra;
                state2.back += state2.extra;
              }
              if (state2.offset > state2.dmax) {
                strm.msg = "invalid distance too far back";
                state2.mode = BAD;
                break;
              }
              state2.mode = MATCH;
            /* falls through */
            case MATCH:
              if (left === 0) {
                break inf_leave;
              }
              copy = _out - left;
              if (state2.offset > copy) {
                copy = state2.offset - copy;
                if (copy > state2.whave) {
                  if (state2.sane) {
                    strm.msg = "invalid distance too far back";
                    state2.mode = BAD;
                    break;
                  }
                }
                if (copy > state2.wnext) {
                  copy -= state2.wnext;
                  from = state2.wsize - copy;
                } else {
                  from = state2.wnext - copy;
                }
                if (copy > state2.length) {
                  copy = state2.length;
                }
                from_source = state2.window;
              } else {
                from_source = output;
                from = put - state2.offset;
                copy = state2.length;
              }
              if (copy > left) {
                copy = left;
              }
              left -= copy;
              state2.length -= copy;
              do {
                output[put++] = from_source[from++];
              } while (--copy);
              if (state2.length === 0) {
                state2.mode = LEN;
              }
              break;
            case LIT:
              if (left === 0) {
                break inf_leave;
              }
              output[put++] = state2.length;
              left--;
              state2.mode = LEN;
              break;
            case CHECK:
              if (state2.wrap) {
                while (bits < 32) {
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold |= input[next++] << bits;
                  bits += 8;
                }
                _out -= left;
                strm.total_out += _out;
                state2.total += _out;
                if (state2.wrap & 4 && _out) {
                  strm.adler = state2.check = /*UPDATE_CHECK(state.check, put - _out, _out);*/
                  state2.flags ? crc32_1(state2.check, output, _out, put - _out) : adler32_1(state2.check, output, _out, put - _out);
                }
                _out = left;
                if (state2.wrap & 4 && (state2.flags ? hold : zswap32(hold)) !== state2.check) {
                  strm.msg = "incorrect data check";
                  state2.mode = BAD;
                  break;
                }
                hold = 0;
                bits = 0;
              }
              state2.mode = LENGTH;
            /* falls through */
            case LENGTH:
              if (state2.wrap && state2.flags) {
                while (bits < 32) {
                  if (have === 0) {
                    break inf_leave;
                  }
                  have--;
                  hold += input[next++] << bits;
                  bits += 8;
                }
                if (state2.wrap & 4 && hold !== (state2.total & 4294967295)) {
                  strm.msg = "incorrect length check";
                  state2.mode = BAD;
                  break;
                }
                hold = 0;
                bits = 0;
              }
              state2.mode = DONE;
            /* falls through */
            case DONE:
              ret = Z_STREAM_END$1;
              break inf_leave;
            case BAD:
              ret = Z_DATA_ERROR$1;
              break inf_leave;
            case MEM:
              return Z_MEM_ERROR$1;
            case SYNC:
            /* falls through */
            default:
              return Z_STREAM_ERROR$1;
          }
        }
      strm.next_out = put;
      strm.avail_out = left;
      strm.next_in = next;
      strm.avail_in = have;
      state2.hold = hold;
      state2.bits = bits;
      if (state2.wsize || _out !== strm.avail_out && state2.mode < BAD && (state2.mode < CHECK || flush !== Z_FINISH$1)) {
        if (updatewindow(strm, strm.output, strm.next_out, _out - strm.avail_out)) ;
      }
      _in -= strm.avail_in;
      _out -= strm.avail_out;
      strm.total_in += _in;
      strm.total_out += _out;
      state2.total += _out;
      if (state2.wrap & 4 && _out) {
        strm.adler = state2.check = /*UPDATE_CHECK(state.check, strm.next_out - _out, _out);*/
        state2.flags ? crc32_1(state2.check, output, _out, strm.next_out - _out) : adler32_1(state2.check, output, _out, strm.next_out - _out);
      }
      strm.data_type = state2.bits + (state2.last ? 64 : 0) + (state2.mode === TYPE ? 128 : 0) + (state2.mode === LEN_ || state2.mode === COPY_ ? 256 : 0);
      if ((_in === 0 && _out === 0 || flush === Z_FINISH$1) && ret === Z_OK$1) {
        ret = Z_BUF_ERROR;
      }
      return ret;
    };
    inflateEnd = (strm) => {
      if (inflateStateCheck(strm)) {
        return Z_STREAM_ERROR$1;
      }
      let state2 = strm.state;
      if (state2.window) {
        state2.window = null;
      }
      strm.state = null;
      return Z_OK$1;
    };
    inflateGetHeader = (strm, head) => {
      if (inflateStateCheck(strm)) {
        return Z_STREAM_ERROR$1;
      }
      const state2 = strm.state;
      if ((state2.wrap & 2) === 0) {
        return Z_STREAM_ERROR$1;
      }
      state2.head = head;
      head.done = false;
      return Z_OK$1;
    };
    inflateSetDictionary = (strm, dictionary) => {
      const dictLength = dictionary.length;
      let state2;
      let dictid;
      let ret;
      if (inflateStateCheck(strm)) {
        return Z_STREAM_ERROR$1;
      }
      state2 = strm.state;
      if (state2.wrap !== 0 && state2.mode !== DICT) {
        return Z_STREAM_ERROR$1;
      }
      if (state2.mode === DICT) {
        dictid = 1;
        dictid = adler32_1(dictid, dictionary, dictLength, 0);
        if (dictid !== state2.check) {
          return Z_DATA_ERROR$1;
        }
      }
      ret = updatewindow(strm, dictionary, dictLength, dictLength);
      if (ret) {
        state2.mode = MEM;
        return Z_MEM_ERROR$1;
      }
      state2.havedict = 1;
      return Z_OK$1;
    };
    inflateReset_1 = inflateReset;
    inflateReset2_1 = inflateReset2;
    inflateResetKeep_1 = inflateResetKeep;
    inflateInit_1 = inflateInit;
    inflateInit2_1 = inflateInit2;
    inflate_2$1 = inflate$2;
    inflateEnd_1 = inflateEnd;
    inflateGetHeader_1 = inflateGetHeader;
    inflateSetDictionary_1 = inflateSetDictionary;
    inflateInfo = "pako inflate (from Nodeca project)";
    inflate_1$2 = {
      inflateReset: inflateReset_1,
      inflateReset2: inflateReset2_1,
      inflateResetKeep: inflateResetKeep_1,
      inflateInit: inflateInit_1,
      inflateInit2: inflateInit2_1,
      inflate: inflate_2$1,
      inflateEnd: inflateEnd_1,
      inflateGetHeader: inflateGetHeader_1,
      inflateSetDictionary: inflateSetDictionary_1,
      inflateInfo
    };
    gzheader = GZheader;
    toString = Object.prototype.toString;
    ({
      Z_NO_FLUSH,
      Z_FINISH,
      Z_OK,
      Z_STREAM_END,
      Z_NEED_DICT,
      Z_STREAM_ERROR,
      Z_DATA_ERROR,
      Z_MEM_ERROR
    } = constants$2);
    Inflate$1.prototype.push = function(data, flush_mode) {
      const strm = this.strm;
      const chunkSize = this.options.chunkSize;
      const dictionary = this.options.dictionary;
      let status, _flush_mode, last_avail_out;
      if (this.ended) return false;
      if (flush_mode === ~~flush_mode) _flush_mode = flush_mode;
      else _flush_mode = flush_mode === true ? Z_FINISH : Z_NO_FLUSH;
      if (toString.call(data) === "[object ArrayBuffer]") {
        strm.input = new Uint8Array(data);
      } else {
        strm.input = data;
      }
      strm.next_in = 0;
      strm.avail_in = strm.input.length;
      for (; ; ) {
        if (strm.avail_out === 0) {
          strm.output = new Uint8Array(chunkSize);
          strm.next_out = 0;
          strm.avail_out = chunkSize;
        }
        status = inflate_1$2.inflate(strm, _flush_mode);
        if (status === Z_NEED_DICT && dictionary) {
          status = inflate_1$2.inflateSetDictionary(strm, dictionary);
          if (status === Z_OK) {
            status = inflate_1$2.inflate(strm, _flush_mode);
          } else if (status === Z_DATA_ERROR) {
            status = Z_NEED_DICT;
          }
        }
        while (strm.avail_in > 0 && status === Z_STREAM_END && strm.state.wrap > 0 && data[strm.next_in] !== 0) {
          inflate_1$2.inflateReset(strm);
          status = inflate_1$2.inflate(strm, _flush_mode);
        }
        switch (status) {
          case Z_STREAM_ERROR:
          case Z_DATA_ERROR:
          case Z_NEED_DICT:
          case Z_MEM_ERROR:
            this.onEnd(status);
            this.ended = true;
            return false;
        }
        last_avail_out = strm.avail_out;
        if (strm.next_out) {
          if (strm.avail_out === 0 || status === Z_STREAM_END) {
            if (this.options.to === "string") {
              let next_out_utf8 = strings.utf8border(strm.output, strm.next_out);
              let tail = strm.next_out - next_out_utf8;
              let utf8str = strings.buf2string(strm.output, next_out_utf8);
              strm.next_out = tail;
              strm.avail_out = chunkSize - tail;
              if (tail) strm.output.set(strm.output.subarray(next_out_utf8, next_out_utf8 + tail), 0);
              this.onData(utf8str);
            } else {
              this.onData(strm.output.length === strm.next_out ? strm.output : strm.output.subarray(0, strm.next_out));
            }
          }
        }
        if (status === Z_OK && last_avail_out === 0) continue;
        if (status === Z_STREAM_END) {
          status = inflate_1$2.inflateEnd(this.strm);
          this.onEnd(status);
          this.ended = true;
          return true;
        }
        if (strm.avail_in === 0) break;
      }
      return true;
    };
    Inflate$1.prototype.onData = function(chunk) {
      this.chunks.push(chunk);
    };
    Inflate$1.prototype.onEnd = function(status) {
      if (status === Z_OK) {
        if (this.options.to === "string") {
          this.result = this.chunks.join("");
        } else {
          this.result = common.flattenChunks(this.chunks);
        }
      }
      this.chunks = [];
      this.err = status;
      this.msg = this.strm.msg;
    };
    Inflate_1$1 = Inflate$1;
    inflate_2 = inflate$1;
    inflateRaw_1$1 = inflateRaw$1;
    ungzip$1 = inflate$1;
    constants = constants$2;
    inflate_1$1 = {
      Inflate: Inflate_1$1,
      inflate: inflate_2,
      inflateRaw: inflateRaw_1$1,
      ungzip: ungzip$1,
      constants
    };
    ({ Deflate, deflate, deflateRaw, gzip } = deflate_1$1);
    ({ Inflate, inflate, inflateRaw, ungzip } = inflate_1$1);
    deflate_1 = deflate;
    inflate_1 = inflate;
  }
});

// host/bridge.js
function host() {
  if (cached) return cached;
  const candidate = globalThis.ColoHost;
  if (!candidate) {
    throw new Error("This page has to run inside the app: the ColoHost bridge is missing.");
  }
  const missing = REQUIRED.filter((name) => typeof candidate[name] !== "function");
  if (missing.length) {
    throw new Error(`The app bridge is incomplete: ColoHost.${missing.join(", ")} missing.`);
  }
  cached = candidate;
  return cached;
}
function hostAvailable() {
  try {
    host();
    return true;
  } catch (_) {
    return false;
  }
}
function log(text) {
  try {
    host().log(String(text));
  } catch (_) {
  }
  if (globalThis.console) console.log("[pokedex]", text);
}
function post(event) {
  try {
    host().event(JSON.stringify(event));
  } catch (error) {
    if (globalThis.console) console.warn("[pokedex] could not post event", event, error);
  }
}
function decodeBase64(text) {
  return import_buffer2.Buffer.from(String(text || ""), "base64");
}
function openDisc() {
  const handle = host().openDisc();
  if (!handle) return null;
  const size = host().size(handle);
  if (!(size >= 0)) {
    try {
      host().close(handle);
    } catch (_) {
    }
    throw new Error("The app could not measure the disc image.");
  }
  return new DiscRange(handle, size);
}
var import_buffer2, MAX_READ, DISC_PATH, REQUIRED, cached, DiscRange;
var init_bridge = __esm({
  "host/bridge.js"() {
    init_buffer_global();
    import_buffer2 = __toESM(require_buffer(), 1);
    MAX_READ = 256 * 1024;
    DISC_PATH = "/disc/GC6E01.iso";
    REQUIRED = ["openDisc", "size", "read", "close", "log", "event"];
    cached = null;
    DiscRange = class {
      constructor(handle, size) {
        this.handle = handle;
        this.size = size;
        this.closed = false;
        this.bytesRead = 0;
      }
      /** Bytes `[offset, offset+length)`, shorter than `length` only at end of file. */
      readAt(offset, length) {
        if (this.closed) throw new Error(`${DISC_PATH} is closed.`);
        const out = import_buffer2.Buffer.alloc(length);
        let done = 0;
        while (done < length) {
          const at = offset + done;
          if (at >= this.size) break;
          const want = Math.min(length - done, MAX_READ, this.size - at);
          const chunk = decodeBase64(host().read(this.handle, at, want));
          if (!chunk.length) break;
          chunk.copy(out, done, 0, Math.min(chunk.length, length - done));
          done += Math.min(chunk.length, length - done);
          this.bytesRead += chunk.length;
        }
        return done === length ? out : out.subarray(0, done);
      }
      close() {
        if (this.closed) return;
        this.closed = true;
        try {
          host().close(this.handle);
        } catch (error) {
          if (globalThis.console) console.warn("[pokedex] close failed", error);
        }
      }
    };
  }
});

// host/fs-shim.js
var fs_shim_exports = {};
__export(fs_shim_exports, {
  basename: () => basename,
  closeSync: () => closeSync,
  crc32: () => crc322,
  createHash: () => createHash,
  crypto: () => crypto,
  default: () => fs_shim_default,
  deflateSync: () => deflateSync,
  dirname: () => dirname,
  existsSync: () => existsSync,
  extname: () => extname,
  fs: () => fs,
  fstatSync: () => fstatSync,
  inflateSync: () => inflateSync,
  join: () => join,
  openSync: () => openSync,
  path: () => path,
  readFileSync: () => readFileSync,
  readSync: () => readSync,
  sep: () => sep,
  statSync: () => statSync,
  zlib: () => zlib
});
function describeFlag(flags) {
  return typeof flags === "number" ? flags : String(flags);
}
function checkPath(path2, operation) {
  if (typeof path2 !== "string" || path2.length === 0) {
    throw new Error(`${operation}: the path must be a non-empty string, got ${typeof path2}.`);
  }
  if (path2 !== DISC_PATH) {
    throw new Error(`${operation}: ${path2} is not readable from the Pokédex stage. The only file the page can open is ${DISC_PATH}.`);
  }
}
function checkReadable(flags, operation) {
  if (flags === void 0) return;
  const text = describeFlag(flags);
  const writable = typeof flags === "number" ? (flags & (1 | 2 | 512)) !== 0 : /[wa+]/.test(text);
  if (writable) throw new Error(`${operation}: ${DISC_PATH} is opened read-only; flags "${text}" request writing.`);
}
function entryOf(fd, operation) {
  const entry = handles.get(fd);
  if (!entry) throw new Error(`${operation}: ${fd} is not an open file descriptor.`);
  return entry;
}
function cacheKey(offset, length) {
  return `${offset}:${length}`;
}
function cacheGet(offset, length) {
  const hit = cache.get(cacheKey(offset, length));
  if (!hit) return null;
  cache.delete(cacheKey(offset, length));
  cache.set(cacheKey(offset, length), hit);
  return hit;
}
function cachePut(offset, length, bytes) {
  if (length > CACHE_ENTRY_MAX) return;
  const key = cacheKey(offset, length);
  if (cache.has(key)) return;
  cache.set(key, bytes);
  cacheBytes += bytes.length;
  while (cacheBytes > CACHE_TOTAL_MAX && cache.size > 1) {
    const [oldest, value] = cache.entries().next().value;
    cache.delete(oldest);
    cacheBytes -= value.length;
  }
}
function cacheClear() {
  cache.clear();
  cacheBytes = 0;
}
function openSync(path2, flags) {
  checkPath(path2, "fs.openSync");
  checkReadable(flags, "fs.openSync");
  const range = openDisc();
  if (!range) throw new Error(`fs.openSync: ${DISC_PATH} could not be opened. Choose a disc image in the app first.`);
  discExists = true;
  const fd = nextFd++;
  handles.set(fd, { range, position: 0 });
  if (handles.size === 1) log(`Pokedex: opened the disc (${range.size} bytes).`);
  return fd;
}
function readSync(fd, buffer, offset, length, position) {
  const entry = entryOf(fd, "fs.readSync");
  if (!buffer || typeof buffer.set !== "function" || typeof buffer.length !== "number") {
    throw new Error("fs.readSync: the target must be a Buffer or Uint8Array.");
  }
  if (offset && typeof offset === "object") {
    ({ offset, length, position } = offset);
  }
  const start = offset === void 0 ? 0 : Number(offset);
  const want = length === void 0 ? buffer.length - start : Number(length);
  if (!Number.isInteger(start) || start < 0 || start > buffer.length) {
    throw new Error(`fs.readSync: offset ${offset} is outside a ${buffer.length}-byte buffer.`);
  }
  if (!Number.isInteger(want) || want < 0 || start + want > buffer.length) {
    throw new Error(`fs.readSync: length ${length} does not fit a ${buffer.length}-byte buffer at ${start}.`);
  }
  if (!want) return 0;
  const at = position === void 0 || position === null ? entry.position : Number(position);
  if (!Number.isInteger(at) || at < 0) throw new Error(`fs.readSync: position ${position} is not a byte offset into ${DISC_PATH}.`);
  if (at >= entry.range.size) return 0;
  const cached2 = cacheGet(at, want);
  const got = cached2 || entry.range.readAt(at, want);
  if (!cached2) cachePut(at, want, got);
  buffer.set(got.subarray(0, Math.min(got.length, want)), start);
  if (position === void 0 || position === null) entry.position = at + got.length;
  return Math.min(got.length, want);
}
function fstatSync(fd) {
  return statOf(entryOf(fd, "fs.fstatSync").range.size);
}
function closeSync(fd) {
  const entry = handles.get(fd);
  if (!entry) return;
  handles.delete(fd);
  entry.range.close();
  if (!handles.size) cacheClear();
}
function readFileSync(path2, options) {
  checkPath(path2, "fs.readFileSync");
  const range = openDisc();
  if (!range) throw new Error(`fs.readFileSync: ${DISC_PATH} could not be opened. Choose a disc image in the app first.`);
  try {
    const bytes = range.readAt(0, range.size);
    if (typeof options === "string") return bytes.toString(options);
    if (options && options.encoding) return bytes.toString(options.encoding);
    return bytes;
  } finally {
    range.close();
  }
}
function existsSync(path2) {
  if (path2 !== DISC_PATH) return false;
  if (discExists) return true;
  try {
    const range = openDisc();
    if (!range) return false;
    discExists = true;
    range.close();
    return true;
  } catch (_) {
    return false;
  }
}
function statOf(size) {
  return {
    size,
    mode: 33060,
    isFile: () => true,
    isDirectory: () => false,
    isFIFO: () => false,
    isSocket: () => false,
    isSymbolicLink: () => false,
    isBlockDevice: () => false,
    isCharacterDevice: () => false
  };
}
function statSync(path2) {
  checkPath(path2, "fs.statSync");
  const range = openDisc();
  if (!range) throw new Error(`fs.statSync: ${DISC_PATH} could not be opened. Choose a disc image in the app first.`);
  try {
    return statOf(range.size);
  } finally {
    range.close();
  }
}
function basename(path2, suffix) {
  const text = String(path2).replace(/\/+$/, "");
  const name = text.slice(text.lastIndexOf("/") + 1);
  if (suffix && name.endsWith(suffix) && name !== suffix) return name.slice(0, -suffix.length);
  return name;
}
function dirname(path2) {
  const text = String(path2).replace(/\/+$/, "");
  const at = text.lastIndexOf("/");
  if (at < 0) return ".";
  if (at === 0) return "/";
  return text.slice(0, at);
}
function extname(path2) {
  const name = basename(path2);
  const at = name.lastIndexOf(".");
  return at <= 0 ? "" : name.slice(at);
}
function normalize(joined) {
  const parts = joined.split("/");
  const out = [];
  for (const part of parts) {
    if (!part || part === ".") continue;
    if (part === "..") {
      out.pop();
      continue;
    }
    out.push(part);
  }
  return `${joined.startsWith("/") ? "/" : ""}${out.join("/")}` || (joined.startsWith("/") ? "/" : ".");
}
function join(...parts) {
  return normalize(parts.filter((part) => part !== void 0 && part !== null && part !== "").map(String).join("/"));
}
function crc322(data, previous = 0) {
  const bytes = toBytes(data);
  let c = (previous ^ 4294967295) >>> 0;
  for (let i = 0; i < bytes.length; i++) c = CRC_TABLE[(c ^ bytes[i]) & 255] ^ c >>> 8;
  return (c ^ 4294967295) >>> 0;
}
function toBytes(value) {
  if (import_buffer3.Buffer.isBuffer(value)) return value;
  if (typeof value === "string") return import_buffer3.Buffer.from(value, "utf8");
  if (value instanceof Uint8Array) return value;
  if (ArrayBuffer.isView(value)) return new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
  if (value instanceof ArrayBuffer) return new Uint8Array(value);
  throw new Error("zlib: expected a Buffer, Uint8Array or string.");
}
function inflateSync(data, options) {
  try {
    return import_buffer3.Buffer.from(inflate_1(toBytes(data), options));
  } catch (error) {
    throw new Error(`zlib.inflateSync: ${error.message || error}`);
  }
}
function deflateSync(data, options) {
  try {
    return import_buffer3.Buffer.from(deflate_1(toBytes(data), options));
  } catch (error) {
    throw new Error(`zlib.deflateSync: ${error.message || error}`);
  }
}
function sha256(bytes) {
  const length = bytes.length;
  const blocks = length + 9 + 63 >> 6 << 6;
  const message2 = new Uint8Array(blocks);
  message2.set(bytes);
  message2[length] = 128;
  const view = new DataView(message2.buffer);
  const bits = length * 8;
  view.setUint32(blocks - 8, Math.floor(bits / 4294967296));
  view.setUint32(blocks - 4, bits >>> 0);
  const h = new Uint32Array([1779033703, 3144134277, 1013904242, 2773480762, 1359893119, 2600822924, 528734635, 1541459225]);
  const w = new Uint32Array(64);
  for (let block = 0; block < blocks; block += 64) {
    for (let i = 0; i < 16; i++) w[i] = view.getUint32(block + i * 4);
    for (let i = 16; i < 64; i++) {
      const a2 = w[i - 15], b2 = w[i - 2];
      const s0 = (a2 >>> 7 | a2 << 25) ^ (a2 >>> 18 | a2 << 14) ^ a2 >>> 3;
      const s1 = (b2 >>> 17 | b2 << 15) ^ (b2 >>> 19 | b2 << 13) ^ b2 >>> 10;
      w[i] = w[i - 16] + s0 + w[i - 7] + s1 >>> 0;
    }
    let [a, b, c, d, e, f, g, hh] = h;
    for (let i = 0; i < 64; i++) {
      const S1 = (e >>> 6 | e << 26) ^ (e >>> 11 | e << 21) ^ (e >>> 25 | e << 7);
      const ch = e & f ^ ~e & g;
      const t1 = hh + S1 + ch + SHA256_K[i] + w[i] >>> 0;
      const S0 = (a >>> 2 | a << 30) ^ (a >>> 13 | a << 19) ^ (a >>> 22 | a << 10);
      const maj = a & b ^ a & c ^ b & c;
      const t2 = S0 + maj >>> 0;
      hh = g;
      g = f;
      f = e;
      e = d + t1 >>> 0;
      d = c;
      c = b;
      b = a;
      a = t1 + t2 >>> 0;
    }
    h[0] += a;
    h[1] += b;
    h[2] += c;
    h[3] += d;
    h[4] += e;
    h[5] += f;
    h[6] += g;
    h[7] += hh;
  }
  const out = new Uint8Array(32);
  const outView = new DataView(out.buffer);
  for (let i = 0; i < 8; i++) outView.setUint32(i * 4, h[i]);
  return import_buffer3.Buffer.from(out);
}
function createHash(algorithm) {
  if (String(algorithm).toLowerCase() !== "sha256") {
    throw new Error(`crypto.createHash: only "sha256" is available in the Pokédex stage, not "${algorithm}".`);
  }
  const chunks = [];
  let total = 0;
  return {
    update(data) {
      const bytes = toBytes(data);
      chunks.push(import_buffer3.Buffer.from(bytes));
      total += bytes.length;
      return this;
    },
    digest(encoding) {
      const joined = import_buffer3.Buffer.concat(chunks, total);
      const hash = sha256(joined);
      return encoding ? hash.toString(encoding) : hash;
    }
  };
}
var import_buffer3, handles, nextFd, discExists, CACHE_ENTRY_MAX, CACHE_TOTAL_MAX, cache, cacheBytes, sep, CRC_TABLE, SHA256_K, fs, path, zlib, crypto, fs_shim_default;
var init_fs_shim = __esm({
  "host/fs-shim.js"() {
    init_buffer_global();
    import_buffer3 = __toESM(require_buffer());
    init_pako_esm();
    init_bridge();
    handles = /* @__PURE__ */ new Map();
    nextFd = 3;
    discExists = false;
    CACHE_ENTRY_MAX = 8 * 1024;
    CACHE_TOTAL_MAX = 256 * 1024;
    cache = /* @__PURE__ */ new Map();
    cacheBytes = 0;
    sep = "/";
    CRC_TABLE = (() => {
      const table = new Uint32Array(256);
      for (let n = 0; n < 256; n++) {
        let c = n;
        for (let k = 0; k < 8; k++) c = c & 1 ? 3988292384 ^ c >>> 1 : c >>> 1;
        table[n] = c >>> 0;
      }
      return table;
    })();
    SHA256_K = new Uint32Array([
      1116352408,
      1899447441,
      3049323471,
      3921009573,
      961987163,
      1508970993,
      2453635748,
      2870763221,
      3624381080,
      310598401,
      607225278,
      1426881987,
      1925078388,
      2162078206,
      2614888103,
      3248222580,
      3835390401,
      4022224774,
      264347078,
      604807628,
      770255983,
      1249150122,
      1555081692,
      1996064986,
      2554220882,
      2821834349,
      2952996808,
      3210313671,
      3336571891,
      3584528711,
      113926993,
      338241895,
      666307205,
      773529912,
      1294757372,
      1396182291,
      1695183700,
      1986661051,
      2177026350,
      2456956037,
      2730485921,
      2820302411,
      3259730800,
      3345764771,
      3516065817,
      3600352804,
      4094571909,
      275423344,
      430227734,
      506948616,
      659060556,
      883997877,
      958139571,
      1322822218,
      1537002063,
      1747873779,
      1955562222,
      2024104815,
      2227730452,
      2361852424,
      2428436474,
      2756734187,
      3204031479,
      3329325298
    ]);
    fs = { openSync, readSync, fstatSync, closeSync, readFileSync, existsSync, statSync };
    path = { basename, dirname, join, extname, sep };
    zlib = { inflateSync, deflateSync, crc32: crc322 };
    crypto = { createHash };
    fs_shim_default = { fs, path, zlib, crypto };
  }
});

// upstream/disc.js
var require_disc = __commonJS({
  "upstream/disc.js"(exports, module) {
    "use strict";
    init_buffer_global();
    var fs2 = (init_fs_shim(), __toCommonJS(fs_shim_exports));
    var Disc = class {
      constructor(file) {
        this.fd = fs2.openSync(file, "r");
        try {
          const head = this.readRaw(0, 32);
          this.blocks = null;
          if (head.toString("ascii", 0, 4) === "CISO") {
            this.blockSize = head.readUInt32LE(4);
            const map = this.readRaw(8, 32768 - 8);
            this.blocks = new Int32Array(map.length).fill(-1);
            for (let i = 0, stored = 0; i < map.length; i++) if (map[i]) this.blocks[i] = stored++;
          }
          const header = this.read(0, 1088);
          this.gameId = header.toString("ascii", 0, 6);
          const fstOffset = header.readUInt32BE(1060), fstSize = header.readUInt32BE(1064);
          if (fstSize > 16777216) throw new Error("The game disc's file table appears to be damaged.");
          this.files = parseFst(this.read(fstOffset, fstSize));
        } catch (error) {
          this.close();
          throw error;
        }
      }
      readRaw(offset, length) {
        const out = import_buffer.Buffer.alloc(length);
        const got = fs2.readSync(this.fd, out, 0, length, offset);
        if (got !== length) throw new Error("The game disc file ended early.");
        return out;
      }
      // Bytes at a disc offset, mapping through the CISO block table when compressed.
      read(offset, length) {
        if (!this.blocks) return this.readRaw(offset, length);
        const out = import_buffer.Buffer.alloc(length);
        for (let done = 0; done < length; ) {
          const block = Math.floor((offset + done) / this.blockSize), within = (offset + done) % this.blockSize;
          const take = Math.min(length - done, this.blockSize - within);
          if (this.blocks[block] >= 0)
            out.set(this.readRaw(32768 + this.blocks[block] * this.blockSize + within, take), done);
          done += take;
        }
        return out;
      }
      file(name) {
        const entry = this.files.get(name.toLowerCase());
        if (!entry) throw new Error(`The game disc has no ${name}.`);
        return this.read(entry.offset, entry.size);
      }
      // The disc offset where the last data the game reads ends: the boot files
      // and apploader, main.dol, the file system table and every file in it.
      dataEnd() {
        const header = this.read(0, 1088), apploader = this.read(9280, 32);
        let end = 9312 + apploader.readUInt32BE(20) + apploader.readUInt32BE(24);
        const dolOffset = header.readUInt32BE(1056);
        end = Math.max(end, dolOffset + dolSize(this.read(dolOffset, 256)));
        end = Math.max(end, header.readUInt32BE(1060) + header.readUInt32BE(1064));
        for (const { offset, size } of this.files.values()) end = Math.max(end, offset + size);
        return end;
      }
      // main.dol, the game's program: the header and every section after it, as a disc extractor writes it.
      dol() {
        const offset = this.read(0, 1088).readUInt32BE(1056);
        return this.read(offset, dolSize(this.read(offset, 256)));
      }
      // How long the image file must be to hold the disc up to `end`. A CISO
      // stores its blocks in order, so that's up to the last stored block before it.
      storedSize(end) {
        if (!this.blocks) return end;
        for (let block = Math.min(Math.ceil(end / this.blockSize), this.blocks.length) - 1; block >= 0; block--)
          if (this.blocks[block] >= 0)
            return 32768 + this.blocks[block] * this.blockSize + Math.min(this.blockSize, end - block * this.blockSize);
        return 32768;
      }
      close() {
        fs2.closeSync(this.fd);
      }
    };
    var OTHER_FORMATS = [
      ["rvz", (head) => head.toString("latin1", 0, 4) === "RVZ"],
      ["wia", (head) => head.toString("latin1", 0, 4) === "WIA"],
      ["gcz", (head) => head.length >= 4 && head.readUInt32LE(0) === 2970337281],
      ["wbfs", (head) => head.toString("latin1", 0, 4) === "WBFS"],
      ["zip", (head) => head.toString("latin1", 0, 4) === "PK"],
      ["7z", (head) => head.toString("latin1", 0, 6) === "7z¼¯'"],
      ["rar", (head) => head.toString("latin1", 0, 4) === "Rar!"]
    ];
    function dolSize(header) {
      let end = 256;
      for (let i = 0; i < 18; i++) {
        const size = header.readUInt32BE(144 + i * 4);
        if (size) end = Math.max(end, header.readUInt32BE(i * 4) + size);
      }
      if (end > 16777216) throw new Error("The game disc's main.dol appears to be damaged.");
      return end;
    }
    function describe(file) {
      const fd = fs2.openSync(file, "r");
      let head, size, ciso = false;
      try {
        size = fs2.fstatSync(fd).size;
        head = import_buffer.Buffer.alloc(1088);
        head = head.subarray(0, fs2.readSync(fd, head, 0, head.length, 0));
        if (head.toString("latin1", 0, 4) === "CISO" && head.length >= 9) {
          const blockSize = head.readUInt32LE(4);
          if (blockSize < 32 || blockSize > 2097152 || head[8] !== 1) return { format: "damaged-ciso", size };
          ciso = true;
          head = import_buffer.Buffer.alloc(1088);
          head = head.subarray(0, fs2.readSync(fd, head, 0, head.length, 32768));
          if (head.length < 1088) return { format: "ciso", size, needed: null };
        }
      } finally {
        fs2.closeSync(fd);
      }
      const other = OTHER_FORMATS.find(([, matches]) => head.length >= 4 && matches(head));
      if (other) return { format: other[0], size };
      if (head.length >= 32 && head.readUInt32BE(24) === 1562156707) return { format: "wii", size };
      if (head.length < 32 || head.readUInt32BE(28) !== 3258163005) return { format: "unknown", size };
      const nul = head.indexOf(0, 32);
      const result = {
        format: ciso ? "ciso" : "iso",
        size,
        gameId: head.toString("latin1", 0, 6),
        revision: head[7],
        title: head.toString("latin1", 32, nul < 0 ? head.length : nul).trim(),
        needed: null
      };
      let disc;
      try {
        disc = new Disc(file);
        result.needed = disc.storedSize(disc.dataEnd());
      } catch (_) {
      } finally {
        disc?.close();
      }
      return result;
    }
    function parseFst(fst) {
      const count = fst.readUInt32BE(8), strings2 = count * 12;
      const files = /* @__PURE__ */ new Map();
      const name = (at) => {
        const start = strings2 + at;
        return fst.toString("latin1", start, fst.indexOf(0, start));
      };
      const dirs = [{ end: count, path: "" }];
      for (let i = 1; i < count; i++) {
        while (i >= dirs[dirs.length - 1].end) dirs.pop();
        const word = fst.readUInt32BE(i * 12), isDir = word >>> 24 === 1;
        const full = dirs[dirs.length - 1].path + name(word & 16777215);
        if (isDir) dirs.push({ end: fst.readUInt32BE(i * 12 + 8), path: `${full}/` });
        else files.set(full.toLowerCase(), { offset: fst.readUInt32BE(i * 12 + 4), size: fst.readUInt32BE(i * 12 + 8) });
      }
      return files;
    }
    module.exports = { Disc, parseFst, describe };
  }
});

// upstream/fsys.js
var require_fsys = __commonJS({
  "upstream/fsys.js"(exports, module) {
    "use strict";
    init_buffer_global();
    var COMPRESSED = 2147483648;
    function lzss(source) {
      if (source.toString("latin1", 0, 4) !== "LZSS") return source;
      const size = source.readUInt32BE(4), out = import_buffer.Buffer.alloc(size), ring = new Uint8Array(4096);
      let from = 16, to = 0, write = 4078, flags = 0;
      while (from < source.length && to < size) {
        flags >>= 1;
        if (!(flags & 256)) {
          flags = source[from++] | 65280;
          if (from >= source.length) break;
        }
        if (flags & 1) {
          const byte = source[from++];
          out[to++] = byte;
          ring[write] = byte;
          write = write + 1 & 4095;
          continue;
        }
        if (from + 1 >= source.length) break;
        const low = source[from], high = source[from + 1];
        from += 2;
        const offset = low | (high & 240) << 4, length = (high & 15) + 3;
        for (let k = 0; k < length && to < size; k++) {
          const byte = ring[offset + k & 4095];
          out[to++] = byte;
          ring[write] = byte;
          write = write + 1 & 4095;
        }
      }
      return out.subarray(0, to);
    }
    function entryAt(archive, record) {
      const name = archive.readUInt32BE(record + 36);
      return {
        id: archive.readUInt32BE(record),
        offset: archive.readUInt32BE(record + 4),
        size: archive.readUInt32BE(record + 8),
        flags: archive.readUInt32BE(record + 12),
        storedSize: archive.readUInt32BE(record + 20),
        type: archive.readUInt32BE(record + 32),
        name: name < archive.length ? archive.toString("latin1", name, archive.indexOf(0, name)) : ""
      };
    }
    function isArchive(archive) {
      return archive.length >= 64 && archive.toString("latin1", 0, 4) === "FSYS";
    }
    function entries(archive) {
      if (!isArchive(archive)) throw new Error("This file of the game disc isn't an archive.");
      const count = archive.readUInt32BE(12), list = archive.readUInt32BE(archive.readUInt32BE(24));
      return Array.from({ length: count }, (_, index) => {
        const entry = entryAt(archive, archive.readUInt32BE(list + index * 4));
        const compressed = (entry.flags & COMPRESSED) !== 0;
        return { id: entry.id, name: entry.name, type: entry.type, data() {
          const stored = archive.subarray(entry.offset, entry.offset + (compressed ? entry.storedSize : entry.size));
          return compressed ? lzss(stored) : stored;
        } };
      });
    }
    function firstEntryId(head) {
      if (!isArchive(head)) return null;
      const table = head.readUInt32BE(24);
      if (table + 4 > head.length) return null;
      const list = head.readUInt32BE(table);
      if (list + 4 > head.length) return null;
      const record = head.readUInt32BE(list);
      return record + 4 > head.length ? null : head.readUInt32BE(record);
    }
    module.exports = { lzss, entries, firstEntryId };
  }
});

// upstream/gx-texture.js
var require_gx_texture = __commonJS({
  "upstream/gx-texture.js"(exports, module) {
    "use strict";
    init_buffer_global();
    var TILES = { 0: [8, 8], 1: [8, 4], 2: [8, 4], 3: [4, 4], 4: [4, 4], 5: [4, 4], 6: [4, 4], 8: [8, 8], 9: [8, 4], 10: [4, 4], 14: [8, 8] };
    var PALETTE = { IA8: 0, RGB565: 1, RGB5A3: 2 };
    function rgb565(value, out, at) {
      const r = value >> 11, g = value >> 5 & 63, b = value & 31;
      out[at] = r << 3 | r >> 2;
      out[at + 1] = g << 2 | g >> 4;
      out[at + 2] = b << 3 | b >> 2;
      out[at + 3] = 255;
    }
    function rgb5a3(value, out, at) {
      if (value & 32768) {
        const r = value >> 10 & 31, g = value >> 5 & 31, b = value & 31;
        out[at] = r << 3 | r >> 2;
        out[at + 1] = g << 3 | g >> 2;
        out[at + 2] = b << 3 | b >> 2;
        out[at + 3] = 255;
        return;
      }
      const a = value >> 12 & 7;
      out[at] = (value >> 8 & 15) * 17;
      out[at + 1] = (value >> 4 & 15) * 17;
      out[at + 2] = (value & 15) * 17;
      out[at + 3] = a << 5 | a << 2 | a >> 1;
    }
    function paletteColor(palette, format, index, out, at) {
      const value = palette && index * 2 + 1 < palette.length ? palette.readUInt16BE(index * 2) : 0;
      if (format === PALETTE.RGB565) rgb565(value, out, at);
      else if (format === PALETTE.RGB5A3) rgb5a3(value, out, at);
      else {
        out[at] = out[at + 1] = out[at + 2] = value & 255;
        out[at + 3] = value >> 8;
      }
    }
    function cmprBlock(source, from, width, height, left, top, out) {
      const first = source.readUInt16BE(from), second = source.readUInt16BE(from + 2), colors = new Uint8Array(16);
      rgb565(first, colors, 0);
      rgb565(second, colors, 4);
      for (let k = 0; k < 3; k++) {
        if (first > second) {
          colors[8 + k] = (2 * colors[k] + colors[4 + k]) / 3;
          colors[12 + k] = (colors[k] + 2 * colors[4 + k]) / 3;
        } else {
          colors[8 + k] = (colors[k] + colors[4 + k]) / 2;
          colors[12 + k] = 0;
        }
      }
      colors[11] = 255;
      colors[15] = first > second ? 255 : 0;
      for (let y = 0; y < 4; y++) {
        const row = source[from + 4 + y];
        for (let x = 0; x < 4; x++) {
          const px = left + x, py = top + y;
          if (px >= width || py >= height) continue;
          const color = (row >> 6 - x * 2 & 3) * 4, at = (py * width + px) * 4;
          out[at] = colors[color];
          out[at + 1] = colors[color + 1];
          out[at + 2] = colors[color + 2];
          out[at + 3] = colors[color + 3];
        }
      }
    }
    function textureSize(format, width, height) {
      const tile = TILES[format];
      if (!tile) return 0;
      const bytes = format === 6 ? 64 : 32;
      return Math.ceil(width / tile[0]) * Math.ceil(height / tile[1]) * bytes;
    }
    function decode(format, width, height, source, palette = null, paletteFormat = 0) {
      const tile = TILES[format];
      if (!tile || source.length < textureSize(format, width, height)) return null;
      const [tileWidth, tileHeight] = tile, out = new Uint8Array(width * height * 4), pixel = new Uint8Array(4);
      let from = 0;
      for (let top = 0; top < height; top += tileHeight) {
        for (let left = 0; left < width; left += tileWidth) {
          if (format === 14) {
            for (let block = 0; block < 4; block++, from += 8)
              cmprBlock(source, from, width, height, left + (block & 1) * 4, top + (block >> 1) * 4, out);
            continue;
          }
          if (format === 6) {
            for (let i = 0; i < 16; i++) {
              const px = left + (i & 3), py = top + (i >> 2);
              if (px >= width || py >= height) continue;
              const at = (py * width + px) * 4;
              out[at + 3] = source[from + i * 2];
              out[at] = source[from + i * 2 + 1];
              out[at + 1] = source[from + 32 + i * 2];
              out[at + 2] = source[from + 33 + i * 2];
            }
            from += 64;
            continue;
          }
          for (let y = 0; y < tileHeight; y++) {
            for (let x = 0; x < tileWidth; x++) {
              const i = y * tileWidth + x;
              switch (format) {
                case 0:
                  pixel[0] = pixel[1] = pixel[2] = pixel[3] = (source[from + (i >> 1)] >> (i & 1 ? 0 : 4) & 15) * 17;
                  break;
                case 1:
                  pixel[0] = pixel[1] = pixel[2] = pixel[3] = source[from + i];
                  break;
                case 2:
                  pixel[0] = pixel[1] = pixel[2] = (source[from + i] & 15) * 17;
                  pixel[3] = (source[from + i] >> 4) * 17;
                  break;
                case 3:
                  pixel[0] = pixel[1] = pixel[2] = source[from + i * 2 + 1];
                  pixel[3] = source[from + i * 2];
                  break;
                case 4:
                  rgb565(source.readUInt16BE(from + i * 2), pixel, 0);
                  break;
                case 5:
                  rgb5a3(source.readUInt16BE(from + i * 2), pixel, 0);
                  break;
                case 8:
                  paletteColor(palette, paletteFormat, source[from + (i >> 1)] >> (i & 1 ? 0 : 4) & 15, pixel, 0);
                  break;
                case 9:
                  paletteColor(palette, paletteFormat, source[from + i], pixel, 0);
                  break;
                default:
                  paletteColor(palette, paletteFormat, source.readUInt16BE(from + i * 2) & 16383, pixel, 0);
              }
              const px = left + x, py = top + y;
              if (px < width && py < height) out.set(pixel, (py * width + px) * 4);
            }
          }
          from += 32;
        }
      }
      return out;
    }
    var STANDALONE = { 144: 5, 69: 6, 176: 14, 68: 3 };
    function decodeStandalone(file) {
      if (file.length < 128) return null;
      const width = file.readUInt16BE(0), height = file.readUInt16BE(2), format = STANDALONE[file[11]];
      if (format === void 0 || !width || !height) return null;
      const rgba = decode(format, width, height, file.subarray(128));
      return rgba && { width, height, rgba };
    }
    module.exports = { decode, decodeStandalone, textureSize };
  }
});

// upstream/hsd-model.js
var require_hsd_model = __commonJS({
  "upstream/hsd-model.js"(exports, module) {
    "use strict";
    init_buffer_global();
    var gx = require_gx_texture();
    var PKX_HEADER = 64;
    var SKELETON = 1 << 0;
    var SKELETON_ROOT = 1 << 1;
    var CLASSICAL_SCALE = 1 << 3;
    var HIDDEN = 1 << 4;
    var PARTICLE = 1 << 5;
    var SPLINE = 1 << 14;
    var POBJ_TYPE = 12288;
    var POBJ_ENVELOPE = 8192;
    var CULL_FRONT = 16384;
    var CULL_BACK = 32768;
    var RENDER_DIFFUSE_VERTEX = 1 << 1;
    var RENDER_XLU = 1 << 30;
    var COORD_MASK = 15;
    var COORD_UV = 0;
    var COLORMAP_MASK = 15 << 16;
    var COLORMAP_ALPHA_MASK = 1 << 16;
    var COLORMAP_MODULATE = 4 << 16;
    var LIGHTMAP_MASK = 240;
    var LIGHTMAP_DIFFUSE = 1 << 4;
    var VA_PNMTXIDX = 0;
    var VA_TEX7MTXIDX = 8;
    var VA_POS = 9;
    var VA_NRM = 10;
    var VA_CLR0 = 11;
    var VA_CLR1 = 12;
    var VA_TEX0 = 13;
    var VA_NULL = 255;
    var DIRECT = 1;
    var INDEX8 = 2;
    var INDEX16 = 3;
    var GX_TEXCOORD_SOURCE0 = 4;
    var GX_MIRROR = 2;
    var QUADS = 128;
    var TRIANGLES = 144;
    var STRIP = 152;
    var FAN = 160;
    var TRACK_CHANNEL = { 1: 3, 2: 4, 3: 5, 5: 6, 6: 7, 7: 8, 8: 0, 9: 1, 10: 2 };
    var TEXTURE_CHANNEL = { 2: 0, 3: 1, 4: 2, 5: 3 };
    var MIN_SCALE = 1e-3;
    var MAX_FRAMES = 1200;
    var FRAME_RATE = 30;
    var Dat = class {
      constructor(file) {
        if (file.length < 32) throw new Error("A model file ended early.");
        const size = file.readUInt32BE(0), dataSize = file.readUInt32BE(4), relocations = file.readUInt32BE(8);
        const roots = file.readUInt32BE(12), references = file.readUInt32BE(16);
        const table = 32 + dataSize + relocations * 4;
        if (size > file.length || table + (roots + references) * 8 > file.length) throw new Error("A model file is damaged.");
        this.data = file.subarray(32, 32 + dataSize);
        this.pointers = /* @__PURE__ */ new Set();
        for (let i = 0; i < relocations; i++) this.pointers.add(file.readUInt32BE(32 + dataSize + i * 4));
        this.roots = /* @__PURE__ */ new Map();
        const strings2 = table + (roots + references) * 8;
        for (let i = 0; i < roots; i++) {
          const name = strings2 + file.readUInt32BE(table + i * 8 + 4);
          this.roots.set(file.toString("latin1", name, file.indexOf(0, name)), file.readUInt32BE(table + i * 8));
        }
      }
      u8(at) {
        return this.data[at];
      }
      u16(at) {
        return this.data.readUInt16BE(at);
      }
      u32(at) {
        return this.data.readUInt32BE(at);
      }
      f32(at) {
        return this.data.readFloatBE(at);
      }
      // A pointer in the file: only words in its relocation table are, and null is 0.
      pointer(at) {
        return this.pointers.has(at) ? this.data.readUInt32BE(at) : 0;
      }
      // The pointers of a null-ended list.
      list(at) {
        const items = [];
        if (at) for (let item; item = this.pointer(at + items.length * 4); ) items.push(item);
        return items;
      }
    };
    function matrixAt(dat, at) {
      const m = new Float32Array(16);
      for (let row = 0; row < 3; row++) for (let column = 0; column < 4; column++) m[column * 4 + row] = dat.f32(at + (row * 4 + column) * 4);
      m[15] = 1;
      return m;
    }
    function readJoints(dat, first) {
      const joints = [], byOffset = /* @__PURE__ */ new Map();
      const walk = (start, parent) => {
        for (let at = start; at; at = dat.pointer(at + 12)) {
          const index = joints.length, inverse = dat.pointer(at + 56);
          joints.push({
            offset: at,
            parent,
            flags: dat.u32(at + 4),
            scale: [dat.f32(at + 32), dat.f32(at + 36), dat.f32(at + 40)],
            rotation: [dat.f32(at + 20), dat.f32(at + 24), dat.f32(at + 28)],
            translation: [dat.f32(at + 44), dat.f32(at + 48), dat.f32(at + 52)],
            inverseBind: inverse ? matrixAt(dat, inverse) : null
          });
          byOffset.set(at, index);
          walk(dat.pointer(at + 8), index);
        }
      };
      walk(first, -1);
      return { joints, byOffset };
    }
    function findSkeleton(joints, index) {
      for (let j = index; j >= 0; j = joints[j].parent) if (joints[j].flags & (SKELETON | SKELETON_ROOT)) return j;
      return -1;
    }
    function readTexture(dat, at, textures, cache2) {
      const image = dat.pointer(at + 76), tlut = dat.pointer(at + 80);
      if (!image) return -1;
      const key = `${image}:${tlut}:${dat.u32(at + 52)}:${dat.u32(at + 56)}`;
      if (cache2.has(key)) return cache2.get(key);
      const pixels = dat.pointer(image), width = dat.u16(image + 4), height = dat.u16(image + 6), format = dat.u32(image + 8);
      let palette = null, paletteFormat = 0;
      if (tlut) {
        const table = dat.pointer(tlut), count = dat.u16(tlut + 12);
        paletteFormat = dat.u32(tlut + 4);
        palette = dat.data.subarray(table, table + count * 2);
      }
      const rgba = gx.decode(format, width, height, dat.data.subarray(pixels, pixels + gx.textureSize(format, width, height)), palette, paletteFormat);
      const index = rgba ? textures.push({ width, height, rgba, wrapS: dat.u32(at + 52), wrapT: dat.u32(at + 56) }) - 1 : -1;
      cache2.set(key, index);
      return index;
    }
    function pickLayer(dat, material) {
      for (let at = dat.pointer(material + 8); at; at = dat.pointer(at + 4)) {
        const flags = dat.u32(at + 64);
        if ((flags & COORD_MASK) !== COORD_UV || (flags & COLORMAP_MASK) === COLORMAP_ALPHA_MASK) continue;
        if (flags & LIGHTMAP_MASK && !(flags & LIGHTMAP_DIFFUSE)) continue;
        if (dat.pointer(at + 76)) return at;
      }
      return 0;
    }
    function readMaterial(dat, at, textures, cache2) {
      const blank = {
        texture: -1,
        source: 0,
        diffuse: [1, 1, 1],
        alpha: 1,
        translucent: false,
        vertexColors: false,
        tint: false,
        translate: [0, 0],
        scale: [1, 1],
        repeat: [1, 1],
        mirrorT: false
      };
      if (!at) return blank;
      const colors = dat.pointer(at + 12), mode = dat.u32(at + 4), alpha = colors ? dat.f32(colors + 12) : 1;
      const material = { ...blank, alpha, translucent: Boolean(mode & RENDER_XLU) || alpha < 1, vertexColors: Boolean(mode & RENDER_DIFFUSE_VERTEX) };
      if (colors) material.diffuse = [dat.u8(colors + 4) / 255, dat.u8(colors + 5) / 255, dat.u8(colors + 6) / 255];
      const layer = pickLayer(dat, at);
      if (!layer) return material;
      material.texture = readTexture(dat, layer, textures, cache2);
      material.source = Math.max(dat.u32(layer + 12) - GX_TEXCOORD_SOURCE0, 0);
      material.tint = (dat.u32(layer + 64) & COLORMAP_MASK) === COLORMAP_MODULATE;
      material.translate = [dat.f32(layer + 40), dat.f32(layer + 44)];
      material.scale = [dat.f32(layer + 28), dat.f32(layer + 32)];
      material.repeat = [dat.u8(layer + 60), dat.u8(layer + 61)];
      material.mirrorT = dat.u32(layer + 56) === GX_MIRROR;
      return material;
    }
    function readAttributes(dat, at) {
      const attributes = [];
      for (let item = at; dat.u32(item) !== VA_NULL; item += 24)
        attributes.push({
          name: dat.u32(item),
          kind: dat.u32(item + 4),
          components: dat.u32(item + 8),
          type: dat.u32(item + 12),
          scale: 2 ** -dat.u8(item + 16),
          stride: dat.u16(item + 18),
          base: dat.pointer(item + 20)
        });
      return attributes;
    }
    var COMPONENT_SIZE = [1, 1, 2, 2, 4];
    function component(data, at, type, scale) {
      switch (type) {
        case 0:
          return data.readUInt8(at) * scale;
        case 1:
          return data.readInt8(at) * scale;
        case 2:
          return data.readUInt16BE(at) * scale;
        case 3:
          return data.readInt16BE(at) * scale;
        default:
          return data.readFloatBE(at);
      }
    }
    function readColor(data, at, type) {
      switch (type) {
        case 0: {
          const v = data.readUInt16BE(at);
          return [(v >> 11) / 31, (v >> 5 & 63) / 63, (v & 31) / 31, 1];
        }
        case 1:
        case 2:
          return [data[at] / 255, data[at + 1] / 255, data[at + 2] / 255, 1];
        case 3: {
          const v = data.readUInt16BE(at);
          return [(v >> 12) / 15, (v >> 8 & 15) / 15, (v >> 4 & 15) / 15, (v & 15) / 15];
        }
        case 4: {
          const v = data.readUIntBE(at, 3);
          return [(v >> 18) / 63, (v >> 12 & 63) / 63, (v >> 6 & 63) / 63, (v & 63) / 63];
        }
        default:
          return [data[at] / 255, data[at + 1] / 255, data[at + 2] / 255, data[at + 3] / 255];
      }
    }
    var COLOR_SIZE = [2, 3, 4, 2, 3, 4];
    function positionCount(attribute) {
      if (attribute.name === VA_POS) return attribute.components === 0 ? 2 : 3;
      if (attribute.name === VA_NRM) return attribute.components === 0 ? 3 : 9;
      return attribute.components === 0 ? 1 : 2;
    }
    function directSize(attribute) {
      if (attribute.name <= VA_TEX7MTXIDX) return 1;
      if (attribute.name === VA_CLR0 || attribute.name === VA_CLR1) return COLOR_SIZE[attribute.type] || 4;
      return positionCount(attribute) * COMPONENT_SIZE[attribute.type];
    }
    function readTriangles(dat, list, size, attributes) {
      const triangles = [], data = dat.data, end = list + size;
      let at = list;
      const readVertex = () => {
        const vertex = new Array(attributes.length);
        attributes.forEach((attribute, i) => {
          if (attribute.kind === DIRECT) {
            vertex[i] = attribute.name <= VA_TEX7MTXIDX ? data[at] : at;
            at += directSize(attribute);
          } else if (attribute.kind === INDEX8) {
            vertex[i] = attribute.base + data[at] * attribute.stride;
            at += 1;
          } else if (attribute.kind === INDEX16) {
            vertex[i] = attribute.base + data.readUInt16BE(at) * attribute.stride;
            at += 2;
          } else vertex[i] = -1;
        });
        return vertex;
      };
      while (at + 3 <= end) {
        const primitive = data[at] & 248;
        if (!primitive) break;
        const count = data.readUInt16BE(at + 1);
        at += 3;
        const vertices = Array.from({ length: count }, readVertex);
        if (primitive === TRIANGLES) for (let i = 0; i + 2 < count; i += 3) triangles.push([vertices[i], vertices[i + 1], vertices[i + 2]]);
        else if (primitive === STRIP) for (let i = 0; i + 2 < count; i++) triangles.push(i & 1 ? [vertices[i + 1], vertices[i], vertices[i + 2]] : [vertices[i], vertices[i + 1], vertices[i + 2]]);
        else if (primitive === FAN) for (let i = 1; i + 1 < count; i++) triangles.push([vertices[0], vertices[i], vertices[i + 1]]);
        else if (primitive === QUADS) for (let i = 0; i + 3 < count; i += 4) triangles.push([vertices[i], vertices[i + 1], vertices[i + 2]], [vertices[i], vertices[i + 2], vertices[i + 3]]);
      }
      return triangles;
    }
    function readEnvelopes(dat, at, byOffset) {
      return dat.list(at).map((envelope) => {
        const parts = [];
        for (let item = envelope; dat.pointer(item); item += 8) {
          const joint = byOffset.get(dat.pointer(item));
          if (joint !== void 0) parts.push({ joint, weight: dat.f32(item + 4) });
        }
        return parts;
      });
    }
    function nodeOf(joints, owner) {
      if (joints[owner].flags & SKELETON_ROOT) return null;
      const skeleton = findSkeleton(joints, owner);
      if (skeleton < 0) return null;
      return { owner, skeleton, kind: skeleton === owner ? "bind" : joints[skeleton].flags & SKELETON_ROOT ? "root" : "skeleton" };
    }
    function makeDrawTable() {
      const draw = [], keys = /* @__PURE__ */ new Map();
      return {
        draw,
        add(parts, node) {
          const key = `${node ? `${node.owner}` : ""}|${parts.map(({ joint, weight, inverse }) => `${joint}:${weight}:${inverse ? 1 : 0}`).join(",")}`;
          if (!keys.has(key)) keys.set(key, draw.push({ parts, node }) - 1);
          return keys.get(key);
        }
      };
    }
    function readShape(dat, pobj, owner, material, materialIndex, model, table) {
      const attributes = readAttributes(dat, dat.pointer(pobj + 8)), flags = dat.u16(pobj + 12);
      const triangles = readTriangles(dat, dat.pointer(pobj + 16), dat.u16(pobj + 14) * 32, attributes);
      if (!triangles.length) return null;
      const find = (name) => attributes.findIndex((attribute) => attribute.name === name);
      const position = find(VA_POS), normal = find(VA_NRM), matrix = find(VA_PNMTXIDX), color = find(VA_CLR0);
      const uvAttribute = find(VA_TEX0 + material.source);
      if (position < 0) return null;
      const enveloped = (flags & POBJ_TYPE) === POBJ_ENVELOPE, { joints } = model, node = enveloped ? nodeOf(joints, owner) : null;
      const envelopes = enveloped ? readEnvelopes(dat, dat.pointer(pobj + 20), model.byOffset) : [];
      const drawOf = (pnmtx) => {
        if (!enveloped) return table.add([{ joint: owner, weight: 1, inverse: false }], null);
        const parts = envelopes[(pnmtx === void 0 ? 0 : pnmtx) / 3 | 0] || [];
        if (!parts.length) return table.add([{ joint: owner, weight: 1, inverse: false }], null);
        const single = parts[0].weight >= 1;
        return table.add((single ? parts.slice(0, 1) : parts).map(({ joint, weight }) => ({ joint, weight: single ? 1 : weight, inverse: !(single && !node) })), node);
      };
      const vertices = /* @__PURE__ */ new Map(), positions = [], normals = [], uvs = [], colors = [], draws = [], index = [];
      const { data } = dat, positionAttribute = attributes[position], normalAttribute = attributes[normal], uvAttr = attributes[uvAttribute], colorAttribute = attributes[color];
      const positionSize = COMPONENT_SIZE[positionAttribute.type], normalSize = normalAttribute ? COMPONENT_SIZE[normalAttribute.type] : 0;
      const add = (vertex) => {
        const key = vertex.join(",");
        const known = vertices.get(key);
        if (known !== void 0) return known;
        const id = draws.length, at = vertex[position];
        for (let k = 0; k < 3; k++) positions.push(k < positionCount(positionAttribute) ? component(data, at + k * positionSize, positionAttribute.type, positionAttribute.scale) : 0);
        if (normalAttribute) for (let k = 0; k < 3; k++) normals.push(component(data, vertex[normal] + k * normalSize, normalAttribute.type, normalAttribute.scale));
        else normals.push(0, 1, 0);
        let u = 0, v = 0;
        if (uvAttr) {
          const size = COMPONENT_SIZE[uvAttr.type];
          u = component(data, vertex[uvAttribute], uvAttr.type, uvAttr.scale);
          v = uvAttr.components ? component(data, vertex[uvAttribute] + size, uvAttr.type, uvAttr.scale) : 0;
        }
        uvs.push(u, v);
        if (colorAttribute) colors.push(...readColor(data, vertex[color], colorAttribute.type));
        draws.push(drawOf(matrix >= 0 ? vertex[matrix] : void 0));
        vertices.set(key, id);
        return id;
      };
      for (const [a, b, c] of triangles) index.push(add(a), add(c), add(b));
      return {
        position: Float32Array.from(positions),
        normal: Float32Array.from(normals),
        uv: Float32Array.from(uvs),
        color: colorAttribute && material.vertexColors ? Float32Array.from(colors) : null,
        index: draws.length > 65535 ? Uint32Array.from(index) : Uint16Array.from(index),
        drawIndex: Uint16Array.from(draws),
        material: materialIndex,
        doubleSided: !(flags & (CULL_FRONT | CULL_BACK))
      };
    }
    function eachDisplayObject(dat, joints, visit) {
      const materials = /* @__PURE__ */ new Map();
      joints.forEach((joint, owner) => {
        if (joint.flags & (SPLINE | PARTICLE | HIDDEN)) return;
        for (let dobj = dat.pointer(joint.offset + 16); dobj; dobj = dat.pointer(dobj + 4)) {
          const material = dat.pointer(dobj + 8);
          if (!materials.has(material)) materials.set(material, materials.size);
          visit(dobj, owner, material, materials.get(material));
        }
      });
    }
    function readShapes(dat, model, table, textures) {
      const shapes = [], materials = [], cache2 = /* @__PURE__ */ new Map();
      eachDisplayObject(dat, model.joints, (dobj, owner, at, index) => {
        materials[index] ||= readMaterial(dat, at, textures, cache2);
        for (let pobj = dat.pointer(dobj + 12); pobj; pobj = dat.pointer(pobj + 4)) {
          const shape = readShape(dat, pobj, owner, materials[index], index, model, table);
          if (shape) shapes.push(shape);
        }
      });
      return { shapes, materials };
    }
    var Track = class {
      constructor(data, at, length, startFrame, fracValue, fracSlope, update) {
        Object.assign(this, { data, ad: at, head: at, length, fracValue, fracSlope, update });
        this.time = Math.trunc(startFrame);
        this.state = 1;
        this.op = this.interpolation = this.pack = this.term = 0;
        this.p0 = this.p1 = this.d0 = this.d1 = 0;
        this.keyPending = this.keyHit = this.slopeDirty = false;
      }
      float(frac) {
        const { data } = this;
        if (frac === 0) {
          const value = data.readFloatLE(this.ad);
          this.ad += 4;
          return value;
        }
        const denominator = 2 ** (frac & 31);
        switch (frac & 224) {
          case 32: {
            const value = data.readInt16LE(this.ad);
            this.ad += 2;
            return value / denominator;
          }
          case 64: {
            const value = data.readUInt16LE(this.ad);
            this.ad += 2;
            return value / denominator;
          }
          case 96: {
            const value = data.readInt8(this.ad);
            this.ad += 1;
            return value / denominator;
          }
          case 128: {
            const value = data[this.ad];
            this.ad += 1;
            return value / denominator;
          }
          default:
            return 0;
        }
      }
      packInfo() {
        let byte = this.data[this.ad++], count = (byte >> 4 & 7) + 1, shift = 3;
        if (!(byte & 128)) return count;
        do {
          byte = this.data[this.ad++];
          count += (byte & 127) * 2 ** shift;
          shift += 7;
        } while (byte & 128);
        return count;
      }
      wait() {
        let value = 0, shift = 0, byte;
        do {
          byte = this.data[this.ad++];
          value += (byte & 127) * 2 ** shift;
          shift += 7;
        } while (byte & 128);
        return value;
      }
      launchKey() {
        if (!this.keyPending) return;
        this.interpolation = this.op;
        this.keyPending = false;
        this.keyHit = true;
        this.p0 = this.p1;
      }
      load() {
        if (this.ad - this.head >= this.length) return 6;
        this.interpolation = this.op;
        if (!this.pack) {
          this.op = this.data[this.ad] & 15;
          this.pack = this.packInfo();
        }
        this.pack--;
        const next = this.state === 1 ? 3 : 4;
        switch (this.op) {
          case 1:
          case 2:
            this.p0 = this.p1;
            this.p1 = this.float(this.fracValue);
            if (this.interpolation !== 5) {
              this.d0 = this.d1;
              this.d1 = 0;
            }
            return this.state = next;
          case 3:
            this.p0 = this.p1;
            this.d0 = this.d1;
            this.p1 = this.float(this.fracValue);
            this.d1 = 0;
            return this.state = next;
          case 4:
            this.p0 = this.p1;
            this.p1 = this.float(this.fracValue);
            this.d0 = this.d1;
            this.d1 = this.float(this.fracSlope);
            return this.state = next;
          case 5:
            this.d0 = this.d1;
            this.d1 = this.float(this.fracSlope);
            return this.state;
          case 6:
            this.launchKey();
            this.p1 = this.float(this.fracValue);
            this.keyPending = true;
            return this.state = next;
          default:
            return 0;
        }
      }
      emit() {
        const { p0, p1, d0, d1, term, time } = this;
        switch (this.interpolation) {
          case 6:
            if (!this.keyHit) return;
            this.keyHit = false;
            this.update(p0);
            return;
          case 1:
            this.update(time >= term ? p1 : p0);
            return;
          case 2:
            if (this.slopeDirty) {
              this.slopeDirty = false;
              if (term) this.d0 = (p1 - p0) / term;
              else {
                this.d0 = 0;
                this.p0 = p1;
              }
            }
            this.update(this.d0 * time + this.p0);
            return;
          case 3:
          case 4:
          case 5:
            this.update(term ? hermite(1 / term, time, p0, p1, d0, d1) : p1);
            return;
          default:
        }
      }
      advance(rate) {
        if (!this.state) return;
        this.time += rate;
        if (this.time < 0) return;
        let state2 = this.state, carry = 0;
        for (; ; ) {
          switch (state2) {
            case 6:
              this.time += carry;
              this.launchKey();
              this.emit();
              this.state = 6;
              return;
            case 1:
            case 2:
              state2 = this.load();
              break;
            case 3:
              if (this.keyHit) this.emit();
              if (this.ad - this.head >= this.length) state2 = 6;
              else {
                this.term = this.wait();
                this.slopeDirty = true;
                state2 = this.state = 2;
              }
              break;
            case 4:
              if (this.term <= this.time) {
                state2 = this.state = 3;
                carry = this.term;
                this.time -= this.term;
                break;
              }
              this.emit();
              this.state = 5;
              return;
            case 5:
              state2 = this.state = 4;
              break;
            default:
              this.state = 0;
              return;
          }
        }
      }
    };
    function hermite(inverse, time, p0, p1, d0, d1) {
      const squared = time * time, inverse2 = inverse * inverse;
      const a = squared * inverse, b = inverse2 * (squared * time), c = 2 * b * inverse, d = 3 * squared * inverse2;
      return d1 * (b - a) + d0 * (time + (b - a) - a) + p0 * (1 + (c - d)) + p1 * (-c + d);
    }
    function readClipRoots(dat, set) {
      return dat.list(dat.pointer(set + 4));
    }
    function clipLength(dat, root) {
      let length = 0;
      const walk = (start) => {
        for (let at = start; at; at = dat.pointer(at + 4)) {
          const aobj = dat.pointer(at + 8);
          if (aobj) length = Math.max(length, dat.f32(aobj + 4));
          walk(dat.pointer(at));
        }
      };
      walk(root);
      return length;
    }
    function bakeClip(dat, joints, firstJoint, root, textureRoot) {
      const frames = Math.max(1, Math.min(MAX_FRAMES, Math.ceil(clipLength(dat, root)))), jointCount = joints.length;
      const values = new Float32Array(frames * jointCount * 9);
      joints.forEach((joint, j) => {
        const rest = [...joint.scale, ...joint.rotation, ...joint.translation];
        for (let frame = 0; frame < frames; frame++) values.set(rest, (frame * jointCount + j) * 9);
      });
      const tracks = [], current = new Float32Array(jointCount * 9);
      joints.forEach((joint, j) => current.set([...joint.scale, ...joint.rotation, ...joint.translation], j * 9));
      const addTracks = (joint, anim) => {
        const aobj = dat.pointer(anim + 8);
        if (!aobj) return;
        for (let at = dat.pointer(aobj + 8); at; at = dat.pointer(at)) {
          const channel = TRACK_CHANNEL[dat.u8(at + 12)], data = dat.pointer(at + 16);
          if (channel === void 0 || !data) continue;
          const slot = joint * 9 + channel, scale = channel < 3;
          tracks.push(new Track(dat.data, data, dat.u32(at + 4), dat.f32(at + 8), dat.u8(at + 13), dat.u8(at + 14), (value) => {
            current[slot] = scale && Math.abs(value) < MIN_SCALE ? MIN_SCALE : value;
          }));
        }
      };
      let next = 0;
      const walk = (start, jointStart) => {
        for (let anim = start, joint = jointStart; anim && joint; anim = dat.pointer(anim + 4), joint = dat.pointer(joint + 12)) {
          addTracks(next++, anim);
          walk(dat.pointer(anim), dat.pointer(joint + 8));
        }
      };
      walk(root, firstJoint);
      const textures = textureRoot ? bakeTextureTracks(dat, joints, firstJoint, textureRoot, frames) : { tracks: [], materials: [] };
      for (let frame = 0; frame < frames; frame++) {
        for (const track of tracks) track.advance(frame ? 1 : 0);
        values.set(current, frame * jointCount * 9);
        for (const track of textures.tracks) track.advance(frame ? 1 : 0);
        for (const material of textures.materials) material.values.set(material.current, frame * 4);
      }
      return { frames, fps: FRAME_RATE, values, materials: textures.materials.map(({ material, values: tracked }) => ({ material, values: tracked })) };
    }
    function bakeTextureTracks(dat, joints, firstJoint, root, frames) {
      const ownerMaterials = /* @__PURE__ */ new Map(), materials = /* @__PURE__ */ new Map(), tracks = [];
      eachDisplayObject(dat, joints, (dobj, _owner, at, index) => ownerMaterials.set(dobj, { at, index }));
      const addTrack = (dobj, textureAnimation) => {
        const known = ownerMaterials.get(dobj), aobj = dat.pointer(textureAnimation + 8);
        if (!known || !aobj) return;
        const layer = pickLayer(dat, known.at);
        if (!layer || dat.u32(layer + 8) !== dat.u32(textureAnimation + 4)) return;
        if (!materials.has(known.index)) materials.set(known.index, {
          material: known.index,
          values: new Float32Array(frames * 4),
          current: Float32Array.of(dat.f32(layer + 40), dat.f32(layer + 44), dat.f32(layer + 28), dat.f32(layer + 32))
        });
        const { current } = materials.get(known.index);
        for (let at = dat.pointer(aobj + 8); at; at = dat.pointer(at)) {
          const slot = TEXTURE_CHANNEL[dat.u8(at + 12)], data = dat.pointer(at + 16);
          if (slot === void 0 || !data) continue;
          tracks.push(new Track(dat.data, data, dat.u32(at + 4), dat.f32(at + 8), dat.u8(at + 13), dat.u8(at + 14), (value) => {
            current[slot] = value;
          }));
        }
      };
      const walk = (start, jointStart) => {
        for (let anim = start, joint = jointStart; anim && joint; anim = dat.pointer(anim + 4), joint = dat.pointer(joint + 12)) {
          for (let item = dat.pointer(anim + 8), dobj = dat.pointer(joint + 16); item && dobj; item = dat.pointer(item), dobj = dat.pointer(dobj + 4))
            for (let texture = dat.pointer(item + 8); texture; texture = dat.pointer(texture)) addTrack(dobj, texture);
          walk(dat.pointer(anim), dat.pointer(joint + 8));
        }
      };
      walk(root, firstJoint);
      return { tracks, materials: [...materials.values()] };
    }
    function open(pkx) {
      const size = pkx.readUInt32BE(0);
      if (pkx.length < PKX_HEADER + 32 || PKX_HEADER + size > pkx.length) throw new Error("A Pokémon's model file is damaged.");
      const dat = new Dat(pkx.subarray(PKX_HEADER, PKX_HEADER + size)), scene = dat.roots.get("scene_data");
      if (scene === void 0) throw new Error("A Pokémon's model file has no scene.");
      const set = dat.list(dat.pointer(scene))[0];
      if (!set) throw new Error("A Pokémon's model file has no model.");
      return { dat, set, firstJoint: dat.pointer(set) };
    }
    function parseModel(pkx) {
      const { dat, set, firstJoint } = open(pkx);
      const { joints, byOffset } = readJoints(dat, firstJoint);
      const table = makeDrawTable(), textures = [];
      const { shapes, materials } = readShapes(dat, { joints, byOffset }, table, textures);
      if (!shapes.length) throw new Error("A Pokémon's model has nothing to draw.");
      return {
        joints: joints.map(({ parent, flags, scale, rotation, translation }) => ({ parent, classicalScale: Boolean(flags & CLASSICAL_SCALE), scale, rotation, translation })),
        inverseBind: joints.map((joint) => joint.inverseBind),
        draw: table.draw,
        shapes,
        materials,
        textures,
        animations: readClipRoots(dat, set).map((root) => Math.ceil(clipLength(dat, root)))
      };
    }
    function parseClip(pkx, index) {
      const { dat, set, firstJoint } = open(pkx);
      const roots = readClipRoots(dat, set);
      if (!roots[index]) throw new Error("That animation isn't in this Pokémon's model.");
      const { joints } = readJoints(dat, firstJoint);
      return bakeClip(dat, joints, firstJoint, roots[index], dat.list(dat.pointer(set + 8))[index] || 0);
    }
    module.exports = { parseModel, parseClip, hermite };
  }
});

// upstream/pokedex.js
var require_pokedex = __commonJS({
  "upstream/pokedex.js"(exports, module) {
    "use strict";
    init_buffer_global();
    var zlib2 = (init_fs_shim(), __toCommonJS(fs_shim_exports));
    var { Disc } = require_disc();
    var fsys = require_fsys();
    var gx = require_gx_texture();
    var hsd = require_hsd_model();
    var REL_DATA_SECTION = 4;
    var SPECIES = { offset: 1186308, count: 413, size: 284 };
    var TRAINERS = { offset: 595588, count: 820, size: 52 };
    var TRAINER_POKEMON = { offset: 648668, count: 5510, size: 80 };
    var MESSAGES = [360516, 411572, 486548];
    var TEAM_SIZE = 6;
    var MODEL_TABLE = { address: 2151091152, size: 12, id: 4 };
    var ABILITY_MESSAGES = 3100;
    var HEAD2 = 512;
    var TYPES = ["Normal", "Fighting", "Flying", "Poison", "Ground", "Rock", "Bug", "Ghost", "Steel", "???", "Fire", "Water", "Grass", "Electric", "Psychic", "Ice", "Dragon", "Dark"];
    var GIFTS = {
      196: "Your partner from the very start of the game.",
      197: "Your partner from the very start of the game.",
      250: "A reward from Mt. Battle.",
      353: "A gift from Duking in the story."
    };
    var BONUS_DISC_GIFTS = {
      25: "Trainers use it. The only way to get one here is a gift held for the Japanese bonus disc.",
      251: "Its model and data are on the disc. The only way to get one here is a gift held for the Japanese bonus disc, or a trade from a Game Boy Advance game."
    };
    var STATUS = {
      shadow: { label: "Shadow", locked: false, note: "A Shadow Pokémon: snag it from a trainer in the story." },
      gift: { label: "Gift", locked: false },
      evolve: { label: "Evolution", locked: false },
      battle: { label: "Battle only", locked: true, note: "Trainers use it, but this game has no way to catch one." },
      hidden: { label: "Hidden on disc", locked: true, note: "Its model and data are on the disc, but nothing in the game uses it. It could only arrive by trade from a Game Boy Advance game." }
    };
    var CASTFORM = [["powalen_f", "Sunny"], ["powalen_w", "Rainy"], ["powalen_i", "Snowy"]];
    var UNOWN_FORMS = [..."abcdefghijklmnopqrstuvwxyz"].map((letter) => [`unknown_${letter}`, letter.toUpperCase()]).concat([["unknown_ex", "!"], ["unknown_qu", "?"]]);
    var NATIONAL_CASTFORM = 351;
    var NATIONAL_UNOWN = 201;
    var UNOWN_SPRITE = "body201a";
    function displayName(text) {
      return text.toLowerCase().replace(new RegExp("(^|[\\s.-])(\\p{L})", "gu"), (_, before, letter) => before + letter.toUpperCase());
    }
    function messageText(data, at, limit = 200) {
      let text = "";
      for (let from = at; from + 2 <= data.length && text.length < limit; ) {
        const unit = data.readUInt16BE(from);
        from += 2;
        if (!unit) break;
        if (unit === 65535) {
          if (data[from] === 0 && text && !/[ -]$/.test(text)) text += " ";
          from += 1;
        } else text += String.fromCharCode(unit);
      }
      return text.trim();
    }
    function readMessages(data, limit) {
      const messages2 = /* @__PURE__ */ new Map();
      for (const table of MESSAGES) {
        const count = data.readUInt16BE(table + 4);
        for (let i = 0; i < count; i++) {
          const key = data.readUInt32BE(table + 16 + i * 8);
          if (!messages2.has(key)) messages2.set(key, messageText(data, table + data.readUInt32BE(table + 20 + i * 8), limit));
        }
      }
      return messages2;
    }
    function relData(rel) {
      const sections = rel.readUInt32BE(16);
      return rel.subarray(rel.readUInt32BE(sections + REL_DATA_SECTION * 8) & ~1);
    }
    function readSpecies(data, messages2) {
      const species = [];
      for (let id = 0; id < SPECIES.count; id++) {
        const at = SPECIES.offset + id * SPECIES.size, national = data.readUInt16BE(at + 18);
        if (!national) continue;
        const name = messages2.get(data.readUInt32BE(at + 24));
        if (!name) continue;
        const height = data.readUInt16BE(at + 10), types = [TYPES[data[at + 48]], TYPES[data[at + 49]]];
        const evolutions = [];
        for (let i = 0; i < 5; i++) {
          const target = data.readUInt16BE(at + 156 + i * 6 + 4);
          if (data[at + 156 + i * 6] && target) evolutions.push(target);
        }
        const abilities = [data[at + 50], data[at + 51]].filter(Boolean).map((ability) => displayName(messages2.get(ABILITY_MESSAGES + ability) || ""));
        species.push({
          id,
          national,
          name: displayName(name),
          types: types[0] === types[1] ? types.slice(0, 1) : types,
          abilities: [...new Set(abilities)].filter(Boolean),
          height: `${Math.floor(height / 100)}'${String(height % 100).padStart(2, "0")}"`,
          weight: `${(data.readUInt16BE(at + 12) / 10).toFixed(1)} lbs`,
          catchRate: data[at + 1],
          stats: Array.from({ length: 6 }, (_, i) => data.readUInt16BE(at + 132 + i * 2)),
          evolutions,
          model: data.readUInt32BE(at + 44),
          sprites: [data.readUInt32BE(at + 268 + 4), data.readUInt32BE(at + 276 + 4)]
        });
      }
      return species;
    }
    function readTeams(data) {
      const onTeam = /* @__PURE__ */ new Set();
      for (let i = 0; i < TRAINERS.count; i++) {
        const first = data.readUInt16BE(TRAINERS.offset + i * TRAINERS.size + 4);
        for (let slot = 0; slot < TEAM_SIZE; slot++) onTeam.add(first + slot);
      }
      const seen = /* @__PURE__ */ new Set(), shadow = /* @__PURE__ */ new Set();
      for (const row of onTeam) {
        if (row >= TRAINER_POKEMON.count) continue;
        const at = TRAINER_POKEMON.offset + row * TRAINER_POKEMON.size, species = data.readUInt16BE(at + 10);
        if (!species) continue;
        seen.add(species);
        if (data[at + 3]) shadow.add(species);
      }
      return { seen, shadow };
    }
    function classify(species, { seen, shadow }) {
      const byId = new Map(species.map((entry) => [entry.id, entry])), from = /* @__PURE__ */ new Map();
      const reached = [...shadow, ...Object.keys(GIFTS).map(Number)];
      for (let i = 0; i < reached.length; i++) {
        for (const target of byId.get(reached[i])?.evolutions || []) {
          if (from.has(target) || shadow.has(target) || GIFTS[target]) continue;
          from.set(target, reached[i]);
          reached.push(target);
        }
      }
      for (const entry of species) {
        const kind = shadow.has(entry.id) ? "shadow" : GIFTS[entry.id] ? "gift" : from.has(entry.id) ? "evolve" : seen.has(entry.id) ? "battle" : "hidden";
        const note = kind === "gift" ? GIFTS[entry.id] : kind === "evolve" ? `Evolve ${byId.get(from.get(entry.id)).name} to get it.` : STATUS[kind].note;
        entry.status = { kind, label: STATUS[kind].label, locked: STATUS[kind].locked, note: BONUS_DISC_GIFTS[entry.id] || note };
      }
    }
    function dolOffset(dol, address) {
      for (let i = 0; i < 18; i++) {
        const start = dol.readUInt32BE(72 + i * 4), size = dol.readUInt32BE(144 + i * 4);
        if (size && address >= start && address < start + size) return dol.readUInt32BE(i * 4) + address - start;
      }
      throw new Error("The game on this disc isn't laid out as it should be.");
    }
    function readDol(disc) {
      const offset = disc.read(0, 1088).readUInt32BE(1056), header = disc.read(offset, 256);
      let end = 0;
      for (let i = 0; i < 18; i++) end = Math.max(end, header.readUInt32BE(i * 4) + header.readUInt32BE(144 + i * 4));
      return disc.read(offset, end);
    }
    function modelFiles(disc) {
      const files = /* @__PURE__ */ new Map();
      for (const [name, { offset, size }] of disc.files) {
        if (!name.startsWith("pkx_")) continue;
        const id = fsys.firstEntryId(disc.read(offset, Math.min(HEAD2, size)));
        if (id !== null) files.set(id, name);
      }
      return files;
    }
    function formsOf(entry, file, disc) {
      const has = (stem2) => disc.files.has(`pkx_${stem2}.fsys`);
      if (entry.national === NATIONAL_UNOWN) return UNOWN_FORMS.filter(([stem2]) => has(stem2)).map(([stem2, label]) => ({ id: stem2, label }));
      if (!file) return [];
      const stem = file.slice("pkx_".length, -".fsys".length), forms = [{ id: stem, label: "Normal" }];
      if (entry.national === NATIONAL_CASTFORM) forms.push(...CASTFORM.filter(([form]) => has(form)).map(([id, label]) => ({ id, label })));
      if (has(`rare_${stem}`)) forms.push({ id: `rare_${stem}`, label: "Shiny" });
      return forms;
    }
    function png(width, height, rgba) {
      const chunk = (type, body) => {
        const out = import_buffer.Buffer.alloc(body.length + 12), name = import_buffer.Buffer.from(type, "latin1");
        out.writeUInt32BE(body.length, 0);
        name.copy(out, 4);
        body.copy(out, 8);
        out.writeUInt32BE(zlib2.crc32(import_buffer.Buffer.concat([name, body])), body.length + 8);
        return out;
      };
      const header = import_buffer.Buffer.alloc(13), rows = import_buffer.Buffer.alloc((width * 4 + 1) * height);
      header.writeUInt32BE(width, 0);
      header.writeUInt32BE(height, 4);
      header.set([8, 6, 0, 0, 0], 8);
      for (let y = 0; y < height; y++) rows.set(rgba.subarray(y * width * 4, (y + 1) * width * 4), y * (width * 4 + 1) + 1);
      return import_buffer.Buffer.concat([import_buffer.Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk("IHDR", header), chunk("IDAT", zlib2.deflateSync(rows)), chunk("IEND", import_buffer.Buffer.alloc(0))]);
    }
    function spritesOf(disc) {
      const sprites = /* @__PURE__ */ new Map();
      for (const entry of fsys.entries(disc.file("poke_body.fsys"))) sprites.set(entry.id, entry).set(entry.name, entry);
      return (id, name) => {
        const sprite = sprites.get(id) || sprites.get(name), image = sprite ? gx.decodeStandalone(sprite.data()) : null;
        return image ? `data:image/png;base64,${png(image.width, image.height, image.rgba).toString("base64")}` : null;
      };
    }
    function readPokedex(rom) {
      const disc = new Disc(rom);
      try {
        const rel = fsys.entries(disc.file("common.fsys")).find((entry) => entry.name === "common_rel");
        if (!rel) throw new Error("The game disc has no Pokémon data.");
        const data = relData(rel.data()), messages2 = readMessages(data), species = readSpecies(data, messages2);
        if (species[0]?.national !== 1 || species[0].stats[0] !== 45) throw new Error("The Pokémon data on this disc isn't where it should be.");
        classify(species, readTeams(data));
        const dol = readDol(disc), files = modelFiles(disc), sprite = spritesOf(disc), table = dolOffset(dol, MODEL_TABLE.address);
        for (const entry of species) {
          const at = table + entry.model * MODEL_TABLE.size + MODEL_TABLE.id;
          entry.forms = formsOf(entry, files.get(dol.readUInt32BE(at)), disc);
          entry.sprite = sprite(entry.sprites[0], entry.national === NATIONAL_UNOWN ? UNOWN_SPRITE : null);
          delete entry.sprites;
          delete entry.model;
          entry.evolutions = entry.evolutions.map((id) => species.find((other) => other.id === id)?.national).filter(Boolean);
        }
        return species.sort((a, b) => a.national - b.national);
      } finally {
        disc.close();
      }
    }
    function create() {
      let list = null, shown = null;
      const read = (rom) => {
        if (list?.rom !== rom) list = { rom, species: readPokedex(rom) };
        return list.species;
      };
      const pkxOf = (rom, national, form) => {
        const entry = read(rom).find((item) => item.national === national);
        if (!entry?.forms.some((item) => item.id === form)) throw new Error("That Pokémon has no such model on this disc.");
        if (shown?.rom === rom && shown.form === form) return shown;
        const disc = new Disc(rom);
        try {
          shown = { rom, form, pkx: import_buffer.Buffer.from(fsys.entries(disc.file(`pkx_${form}.fsys`))[0].data()) };
        } finally {
          disc.close();
        }
        return shown;
      };
      return {
        list: read,
        model: (rom, national, form) => hsd.parseModel(pkxOf(rom, national, form).pkx),
        clip: (rom, national, form, index) => hsd.parseClip(pkxOf(rom, national, form).pkx, index)
      };
    }
    module.exports = { create, readPokedex, classify, displayName, messageText, readMessages, relData, readDol, dolOffset, png, TYPES, SPECIES, GIFTS, BONUS_DISC_GIFTS };
  }
});

// host/pokedex-stage.js
init_buffer_global();
import * as THREE2 from "./three.module.js";

// upstream/model-rig.js
init_buffer_global();
import * as THREE from "./three.module.js";
function jointMatrix(scale, rotation, translation, parentScale, out) {
  const sinX = Math.sin(rotation[0]), cosX = Math.cos(rotation[0]), sinY = Math.sin(rotation[1]), cosY = Math.cos(rotation[1]);
  const sinZ = Math.sin(rotation[2]), cosZ = Math.cos(rotation[2]);
  let sx0 = scale[0], sy0 = scale[1], sz0 = scale[2], sx1 = sx0, sy1 = sy0, sz1 = sz0, sx2 = sx0, sy2 = sy0, sz2 = sz0;
  if (parentScale) {
    const [px, py, pz] = parentScale, ix = 1 / px, iy = 1 / py, iz = 1 / pz;
    sy2 *= py * ix;
    sz2 *= pz * ix;
    sx1 *= px * iy;
    sz1 *= pz * iy;
    sx0 *= px * iz;
    sy0 *= py * iz;
  }
  const e = out.elements;
  e[0] = cosZ * sx2 * cosY;
  e[1] = sinZ * sx1 * cosY;
  e[2] = -sx0 * sinY;
  e[3] = 0;
  e[4] = sy2 * (cosZ * sinX * sinY - cosX * sinZ);
  e[5] = sy1 * (sinZ * sinX * sinY + cosX * cosZ);
  e[6] = cosY * sy0 * sinX;
  e[7] = 0;
  e[8] = sz2 * (cosZ * cosX * sinY + sinX * sinZ);
  e[9] = sz1 * (sinZ * cosX * sinY - sinX * cosZ);
  e[10] = cosY * sz0 * cosX;
  e[11] = 0;
  e[12] = translation[0];
  e[13] = translation[1];
  e[14] = translation[2];
  e[15] = 1;
  return out;
}
function placeTexture(texture, material, translateU, translateV, scaleU, scaleV) {
  const s = Math.abs(scaleU) < Number.EPSILON ? 0 : material.repeat[0] / scaleU, t = Math.abs(scaleV) < Number.EPSILON ? 0 : material.repeat[1] / scaleV;
  texture.repeat.set(s, t);
  texture.offset.set(-translateU * s, -(translateV + (material.mirrorT && t ? 1 / t : 0)) * t);
}
function createRig(rig, makeMesh) {
  const count = rig.joints.length;
  const world = rig.joints.map(() => new THREE.Matrix4());
  const inverseBind = rig.inverseBind.map((m) => m ? new THREE.Matrix4().fromArray(m) : new THREE.Matrix4());
  const drawMatrices = rig.draw.map(() => new THREE.Matrix4());
  const meshes = rig.shapes.map(makeMesh);
  const local = new THREE.Matrix4(), product = new THREE.Matrix4(), right = new THREE.Matrix4(), skeleton = new THREE.Matrix4();
  const scales = rig.joints.map(() => [1, 1, 1]), hasScale = new Uint8Array(count);
  const rest = new Float32Array(count * 9);
  rig.joints.forEach((joint, j) => rest.set([...joint.scale, ...joint.rotation, ...joint.translation], j * 9));
  function nodeMatrix({ owner, skeleton: x, kind }) {
    if (kind === "bind") return right.copy(inverseBind[x]).invert();
    if (kind === "root") skeleton.copy(world[x]);
    else skeleton.multiplyMatrices(world[x], inverseBind[x]);
    return right.copy(skeleton).invert().multiply(world[owner]);
  }
  return {
    meshes,
    world,
    // `values` holds nine values for each joint: its scale, rotation and translation.
    pose(values = rest) {
      for (let j = 0; j < count; j++) {
        const joint = rig.joints[j], parent = joint.parent, o = j * 9, scale = scales[j];
        const parentScale = parent >= 0 && hasScale[parent] ? scales[parent] : null;
        if (joint.classicalScale) {
          hasScale[j] = parentScale ? 1 : 0;
          if (parentScale) {
            scale[0] = parentScale[0];
            scale[1] = parentScale[1];
            scale[2] = parentScale[2];
          }
        } else {
          hasScale[j] = 1;
          scale[0] = values[o] * (parentScale ? parentScale[0] : 1);
          scale[1] = values[o + 1] * (parentScale ? parentScale[1] : 1);
          scale[2] = values[o + 2] * (parentScale ? parentScale[2] : 1);
        }
        jointMatrix(values.subarray(o, o + 3), values.subarray(o + 3, o + 6), values.subarray(o + 6, o + 9), parentScale, local);
        if (parent >= 0) world[j].multiplyMatrices(world[parent], local);
        else world[j].copy(local);
      }
      rig.draw.forEach(({ parts, node }, d) => {
        const out = drawMatrices[d];
        if (parts.length === 1 && parts[0].weight === 1) {
          if (parts[0].inverse) out.multiplyMatrices(world[parts[0].joint], inverseBind[parts[0].joint]);
          else out.copy(world[parts[0].joint]);
        } else {
          out.elements.fill(0);
          for (const { joint, weight, inverse } of parts) {
            if (inverse) product.multiplyMatrices(world[joint], inverseBind[joint]);
            else product.copy(world[joint]);
            for (let e = 0; e < 16; e++) out.elements[e] += product.elements[e] * weight;
          }
        }
        if (node) out.multiply(nodeMatrix(node));
      });
      for (const { shape, geometry } of meshes) {
        const position = geometry.attributes.position.array, normal = geometry.attributes.normal.array;
        for (let i = 0, n = shape.drawIndex.length; i < n; i++) {
          const m = drawMatrices[shape.drawIndex[i]].elements, o = i * 3;
          const x = shape.position[o], y = shape.position[o + 1], z = shape.position[o + 2];
          position[o] = m[0] * x + m[4] * y + m[8] * z + m[12];
          position[o + 1] = m[1] * x + m[5] * y + m[9] * z + m[13];
          position[o + 2] = m[2] * x + m[6] * y + m[10] * z + m[14];
          const nx = shape.normal[o], ny = shape.normal[o + 1], nz = shape.normal[o + 2];
          const tx = m[0] * nx + m[4] * ny + m[8] * nz, ty = m[1] * nx + m[5] * ny + m[9] * nz, tz = m[2] * nx + m[6] * ny + m[10] * nz;
          const length = Math.hypot(tx, ty, tz) || 1;
          normal[o] = tx / length;
          normal[o + 1] = ty / length;
          normal[o + 2] = tz / length;
        }
        geometry.attributes.position.needsUpdate = true;
        geometry.attributes.normal.needsUpdate = true;
      }
    }
  };
}

// host/pokedex-stage.js
var import_pokedex = __toESM(require_pokedex(), 1);
init_bridge();
var $ = (id) => document.getElementById(id);
var FOV = 30;
var VIEW = { yaw: -0.45, pitch: 0.12 };
var SHORTEST_MOTION = 20;
var MODEL_CACHE_LIMIT = 4;
var MODEL_TIMEOUT_MS = 5e3;
var IDLE_MS = 15e3;
var WRAP = [THREE2.ClampToEdgeWrapping, THREE2.RepeatWrapping, THREE2.MirroredRepeatWrapping];
var STATS = ["HP", "Attack", "Defense", "Sp. Atk", "Sp. Def", "Speed"];
var MAX_STAT = 255;
var state = {
  dex: null,
  species: [],
  byNational: /* @__PURE__ */ new Map(),
  selected: null,
  form: null,
  request: 0,
  viewer: null,
  phase: "idle",
  // idle | busy | error | ok
  frames: 0,
  error: null
};
var models = /* @__PURE__ */ new Map();
var message = (error) => String(error && error.message ? error.message : error);
function setStatus(text, { busy = false, error = false, context = null } = {}) {
  const panel = $("pokedex-status");
  $("pokedex-status-text").textContent = text || "";
  panel.classList.toggle("loading", Boolean(busy));
  panel.classList.toggle("error", Boolean(error));
  panel.hidden = !text;
  state.phase = error ? "error" : busy ? "busy" : text ? "idle" : "ok";
  state.error = error ? text : null;
  if (error) post({ type: "error", message: text });
  else if (busy) post({ type: "progress", detail: text, ...context || {} });
  if (busy || error) log(text);
}
function settled(national, form) {
  post({ type: "ready", national, form: form || "default" });
}
function fail(error) {
  const text = message(error);
  setStatus(text, { error: true });
  $("stage").classList.remove("ready");
}
function createViewer(canvas) {
  const renderer = new THREE2.WebGLRenderer({ canvas, antialias: true, alpha: true });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
  renderer.outputColorSpace = THREE2.SRGBColorSpace;
  renderer.setClearColor(0, 0);
  const scene = new THREE2.Scene(), camera = new THREE2.PerspectiveCamera(FOV, 1, 0.1, 1e3), turntable = new THREE2.Group();
  scene.add(new THREE2.HemisphereLight(16777215, 9412528, 1.7), turntable);
  const sun = new THREE2.DirectionalLight(16777215, 1.9);
  sun.position.set(-0.6, 1.4, 1.6);
  scene.add(sun);
  const view = { ...VIEW, distance: 10, min: 4, max: 30, home: 10 };
  let shown = null, disposed = false, dragging = false, lastPointer = null;
  const pointers = /* @__PURE__ */ new Map();
  const turn = (yaw, pitch) => {
    view.yaw += yaw;
    view.pitch = Math.max(-0.7, Math.min(1.1, view.pitch + pitch));
  };
  function place() {
    turntable.rotation.y = view.yaw;
    camera.position.set(0, Math.sin(view.pitch) * view.distance, Math.cos(view.pitch) * view.distance);
    camera.lookAt(0, 0, 0);
  }
  function showFrame(index) {
    if (!shown || !shown.clip) return;
    const { rig, clip, jointCount, materials } = shown, at = index * jointCount * 9;
    rig.pose(clip.values.subarray(at, at + jointCount * 9));
    for (const { material, values } of clip.materials) {
      const { map, source } = materials[material];
      if (map) placeTexture(map, source, values[index * 4], values[index * 4 + 1], values[index * 4 + 2], values[index * 4 + 3]);
    }
  }
  function clearModel() {
    if (!shown) return;
    for (const { mesh, geometry } of shown.rig.meshes) {
      turntable.remove(mesh);
      geometry.dispose();
      mesh.material.dispose();
    }
    for (const { map } of shown.materials) map?.dispose();
    for (const texture of shown.textures) texture.dispose();
    shown = null;
  }
  function setModel(data, clip) {
    clearModel();
    const textures = data.textures.map((source) => {
      const texture = new THREE2.DataTexture(source.rgba, source.width, source.height, THREE2.RGBAFormat);
      texture.colorSpace = THREE2.SRGBColorSpace;
      texture.wrapS = WRAP[source.wrapS] || THREE2.ClampToEdgeWrapping;
      texture.wrapT = WRAP[source.wrapT] || THREE2.ClampToEdgeWrapping;
      texture.magFilter = THREE2.LinearFilter;
      texture.minFilter = THREE2.LinearMipmapLinearFilter;
      texture.generateMipmaps = true;
      texture.needsUpdate = true;
      return texture;
    });
    const materials = data.materials.map((source) => {
      const map = source.texture >= 0 ? textures[source.texture].clone() : null;
      if (map) {
        map.needsUpdate = true;
        placeTexture(map, source, source.translate[0], source.translate[1], source.scale[0], source.scale[1]);
      }
      return { source, map, color: new THREE2.Color().setRGB(...map && !source.tint ? [1, 1, 1] : source.diffuse, THREE2.SRGBColorSpace) };
    });
    const makeMesh = (shape) => {
      const geometry = new THREE2.BufferGeometry(), { source, map, color } = materials[shape.material];
      geometry.setAttribute("position", new THREE2.BufferAttribute(new Float32Array(shape.position.length), 3).setUsage(THREE2.DynamicDrawUsage));
      geometry.setAttribute("normal", new THREE2.BufferAttribute(new Float32Array(shape.normal.length), 3).setUsage(THREE2.DynamicDrawUsage));
      geometry.setAttribute("uv", new THREE2.BufferAttribute(shape.uv, 2));
      if (shape.color) geometry.setAttribute("color", new THREE2.BufferAttribute(shape.color, 4));
      geometry.setIndex(new THREE2.BufferAttribute(shape.index, 1));
      const mesh = new THREE2.Mesh(geometry, new THREE2.MeshLambertMaterial({
        map,
        color,
        vertexColors: Boolean(shape.color),
        opacity: source.alpha,
        transparent: source.translucent,
        depthWrite: !source.translucent,
        alphaTest: source.translucent ? 0 : 0.4,
        side: shape.doubleSided ? THREE2.DoubleSide : THREE2.FrontSide
      }));
      mesh.frustumCulled = false;
      turntable.add(mesh);
      return { shape, mesh, geometry };
    };
    const rig = createRig(data, makeMesh);
    shown = { rig, clip, jointCount: data.joints.length, materials, textures };
    if (clip) showFrame(0);
    else rig.pose();
    const box = new THREE2.Box3();
    for (const { geometry } of rig.meshes) {
      geometry.computeBoundingBox();
      box.union(geometry.boundingBox);
    }
    const center = box.getCenter(new THREE2.Vector3()), size = box.getSize(new THREE2.Vector3()), radius = Math.max(size.x, size.y, size.z) / 2;
    for (const { mesh } of rig.meshes) mesh.position.copy(center).negate();
    const half = THREE2.MathUtils.degToRad(FOV / 2);
    view.home = view.distance = radius / Math.tan(Math.min(half, Math.atan(Math.tan(half) * camera.aspect))) * 1.3;
    view.min = view.home * 0.35;
    view.max = view.home * 2.2;
    camera.near = view.home / 50;
    camera.far = view.home * 12;
    camera.updateProjectionMatrix();
    frame = 0;
    wake();
    redraw();
  }
  function setClip(clip) {
    if (!shown) return;
    shown.clip = clip;
    frame = 0;
    wake();
    redraw();
  }
  const measure = () => {
    const [a, b] = [...pointers.values()];
    return Math.hypot(a.x - b.x, a.y - b.y) || 1;
  };
  canvas.addEventListener("pointerdown", (event) => {
    pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
    canvas.setPointerCapture(event.pointerId);
    dragging = true;
    lastPointer = { x: event.clientX, y: event.clientY };
  });
  canvas.addEventListener("pointermove", (event) => {
    if (!pointers.has(event.pointerId)) return;
    const before = pointers.size === 2 ? measure() : 0;
    pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
    if (pointers.size >= 2) {
      const scale = before / measure();
      view.distance = Math.max(view.min, Math.min(view.max, view.distance * scale));
      return;
    }
    if (!dragging || !lastPointer) return;
    turn((event.clientX - lastPointer.x) * 0.01, (event.clientY - lastPointer.y) * 6e-3);
    lastPointer = { x: event.clientX, y: event.clientY };
  });
  const release = (event) => {
    pointers.delete(event.pointerId);
    if (pointers.size < 2) lastPointer = pointers.size ? [...pointers.values()][0] : null;
    if (!pointers.size) dragging = false;
  };
  canvas.addEventListener("pointerup", release);
  canvas.addEventListener("pointercancel", release);
  canvas.addEventListener("wheel", (event) => {
    event.preventDefault();
    view.distance = Math.max(view.min, Math.min(view.max, view.distance * Math.exp(event.deltaY * 1e-3)));
  }, { passive: false });
  canvas.addEventListener("keydown", (event) => {
    const step = { ArrowLeft: [-0.2, 0], ArrowRight: [0.2, 0], ArrowUp: [0, -0.1], ArrowDown: [0, 0.1] }[event.key];
    if (!step) return;
    event.preventDefault();
    turn(...step);
  });
  canvas.addEventListener("dblclick", () => Object.assign(view, VIEW, { distance: view.home }));
  function resize() {
    const { clientWidth: width, clientHeight: height } = canvas.parentElement;
    if (!width || !height) return;
    renderer.setSize(width, height, false);
    camera.aspect = width / height;
    camera.updateProjectionMatrix();
    redraw();
  }
  const observer = new ResizeObserver(resize);
  observer.observe(canvas.parentElement);
  let running = false, started = 0, frame = 0, lastDraw = -Infinity, lastActive = performance.now(), background = document.hidden, redrawQueued = false;
  const listening = new AbortController();
  const rate = () => shown && shown.clip ? shown.clip.fps : 30;
  const draw = (now) => {
    const clip = shown && shown.clip;
    if (clip) {
      frame = Math.floor((now - started) / 1e3 * clip.fps % clip.frames + clip.frames) % clip.frames;
      showFrame(frame);
    }
    place();
    renderer.render(scene, camera);
    lastDraw = now;
    state.frames++;
  };
  function tick(now) {
    if (!running) return;
    if (background || now - lastActive > IDLE_MS) {
      running = false;
      return;
    }
    if (dragging || now - lastDraw >= 1e3 / rate() - 2) draw(now);
    requestAnimationFrame(tick);
  }
  function wake() {
    lastActive = performance.now();
    if (running || background || disposed) return;
    running = true;
    started = performance.now() - frame / rate() * 1e3;
    requestAnimationFrame(tick);
  }
  function redraw() {
    wake();
    if (running || redrawQueued || disposed) return;
    redrawQueued = true;
    requestAnimationFrame((now) => {
      redrawQueued = false;
      if (!disposed) {
        started = now - frame / rate() * 1e3;
        draw(now);
      }
    });
  }
  for (const type of ["pointerdown", "pointermove", "wheel", "keydown", "dblclick"]) canvas.addEventListener(type, wake, { passive: true });
  window.addEventListener("blur", () => {
    background = true;
  }, { signal: listening.signal });
  window.addEventListener("focus", () => {
    background = false;
    wake();
  }, { signal: listening.signal });
  document.addEventListener("visibilitychange", () => {
    background = document.hidden;
    wake();
  }, { signal: listening.signal });
  resize();
  return {
    setModel,
    setClip,
    // Frees every GPU resource and the WebGL context itself.
    dispose() {
      disposed = true;
      running = false;
      listening.abort();
      observer.disconnect();
      clearModel();
      renderer.dispose();
      renderer.forceContextLoss();
    }
  };
}
function viewer() {
  if (state.viewer) return state.viewer;
  try {
    state.viewer = createViewer($("stage"));
  } catch (error) {
    throw new Error(`The 3D view could not start (${message(error)}).`);
  }
  return state.viewer;
}
var openingMotion = (animations) => {
  const index = animations.findIndex((frames) => frames >= SHORTEST_MOTION);
  return index >= 0 ? index : animations.length ? 0 : -1;
};
function loadModel(national, form) {
  const key = `${national}:${form}`;
  if (models.has(key)) {
    const hit = models.get(key);
    models.delete(key);
    models.set(key, hit);
    return hit;
  }
  const data = state.dex.model(DISC_PATH, national, form);
  const motion = openingMotion(data.animations);
  let clip = null;
  if (motion >= 0) {
    try {
      clip = state.dex.clip(DISC_PATH, national, form, motion);
    } catch (error) {
      log(`Pokedex: no motion for #${national} ${form} (${message(error)}); showing the rest pose.`);
    }
  }
  const entry = { data, clip, motion };
  models.set(key, entry);
  while (models.size > MODEL_CACHE_LIMIT) models.delete(models.keys().next().value);
  return entry;
}
var number = (national) => `#${String(national).padStart(3, "0")}`;
function renderInfo(entry) {
  $("pokedex-info").hidden = false;
  $("pokedex-number").textContent = number(entry.national);
  $("pokedex-name").textContent = entry.name;
  $("pokedex-types").replaceChildren(...entry.types.map((type) => {
    const pill = document.createElement("span");
    pill.className = "pokedex-type";
    pill.dataset.type = String(type).toLowerCase();
    pill.textContent = type;
    return pill;
  }));
  const availability = $("pokedex-availability");
  availability.dataset.kind = entry.status.kind;
  availability.classList.toggle("locked", entry.status.locked);
  $("pokedex-availability-label").textContent = entry.status.label;
  $("pokedex-availability-note").textContent = entry.status.note || "";
  $("pokedex-stats").replaceChildren(...entry.stats.flatMap((value, index) => {
    const label = document.createElement("dt"), row = document.createElement("dd"), bar = document.createElement("i"), text = document.createElement("span");
    label.textContent = STATS[index];
    text.textContent = value;
    bar.style.setProperty("--stat", `${Math.round(value / MAX_STAT * 100)}%`);
    row.append(text, bar);
    return [label, row];
  }));
  $("pokedex-height").textContent = entry.height;
  $("pokedex-weight").textContent = entry.weight;
  $("pokedex-abilities").textContent = entry.abilities.join(", ") || "—";
  const next = entry.evolutions.map((national) => state.byNational.get(national)).filter(Boolean);
  $("pokedex-evolves-label").hidden = $("pokedex-evolves").hidden = !next.length;
  $("pokedex-evolves").replaceChildren(...next.map((target) => {
    const link = document.createElement("button");
    link.type = "button";
    link.className = "pokedex-evolution";
    link.textContent = target.name;
    link.addEventListener("click", () => select(target.national, "default", { fromUser: true }));
    return link;
  }));
}
function renderForms(entry, chosen) {
  const field = $("pokedex-form-field"), select2 = $("pokedex-form");
  field.hidden = entry.forms.length < 2;
  select2.replaceChildren(...entry.forms.map((form) => new Option(form.label, form.id)));
  if (chosen) select2.value = chosen;
  select2.onchange = () => onFormChange(select2.value);
}
var onFormChange = () => {
};
function resolveForm(entry, form) {
  if (!entry.forms.length) return null;
  if (!form || form === "default") return entry.forms[0].id;
  const match = entry.forms.find((item) => item.id === form);
  if (!match) throw new Error(`${entry.name} has no "${form}" model on this disc.`);
  return match.id;
}
function select(national, form, { fromUser = false } = {}) {
  const mine = ++state.request;
  try {
    const entry = state.byNational.get(Number(national));
    if (!entry) throw new Error(`This disc has no Pokémon #${national}.`);
    const resolved = resolveForm(entry, form);
    state.selected = entry;
    state.form = resolved;
    renderInfo(entry);
    renderForms(entry, resolved);
    onFormChange = (value) => select(entry.national, value, { fromUser: true });
    if (fromUser) post({ type: "select", national: entry.national, form: resolved || "default" });
    if (!resolved) {
      setStatus(`${entry.name} has no model on this disc.`);
      $("stage").classList.remove("ready");
      settled(entry.national);
      return;
    }
    setStatus(`Reading ${entry.name} from your disc…`, {
      busy: true,
      // Marked as a model read so the host can time it (and name it in its watchdog message).
      context: { stage: "model", national: entry.national, form: resolved }
    });
    $("stage").classList.remove("ready");
    requestAnimationFrame(() => {
      if (mine !== state.request) return;
      const started = performance.now();
      const guard = setTimeout(() => {
        if (mine !== state.request || state.phase !== "busy") return;
        fail(new Error(`Reading ${entry.name} took longer than ${MODEL_TIMEOUT_MS / 1e3} seconds. The stage stopped waiting; pick another Pokémon.`));
      }, MODEL_TIMEOUT_MS);
      try {
        const { data, clip } = loadModel(entry.national, resolved);
        if (mine !== state.request) {
          clearTimeout(guard);
          return;
        }
        viewer().setModel(data, clip);
        clearTimeout(guard);
        const elapsed = Math.round(performance.now() - started);
        log(`Pokedex: showed #${entry.national} (${resolved}) in ${elapsed} ms: ${data.shapes.length} shapes, ${data.joints.length} joints, ${data.materials.length} materials.`);
        setStatus("");
        settled(entry.national, resolved);
        requestAnimationFrame(() => {
          if (mine !== state.request) return;
          $("stage").classList.add("ready");
        });
      } catch (error) {
        clearTimeout(guard);
        if (mine === state.request) fail(error);
      }
    });
  } catch (error) {
    if (mine === state.request) fail(error);
  }
}
function readQuery() {
  const params = new URLSearchParams(window.location.search);
  const national = Number(params.get("national"));
  const form = params.get("form") || "default";
  return { national: Number.isFinite(national) && national > 0 ? national : 0, form };
}
function firstWithModel() {
  const found = state.species.find((entry) => entry.forms.length);
  return found ? found.national : state.species[0]?.national || 0;
}
function boot() {
  window.pokedexApi = {
    /** Kotlin's entry point. */
    select: (national, form) => select(national, form === void 0 ? "default" : form),
    /** Every species on the disc, as pokedex.js returns it. */
    list: () => state.species,
    /** One species record, or null. */
    info: (national) => state.byNational.get(Number(national)) || null,
    /** Diagnostics for the harness and the app's log, not part of the bridge contract. */
    status: () => ({
      phase: state.phase,
      error: state.error,
      species: state.species.length,
      national: state.selected ? state.selected.national : 0,
      form: state.form,
      frames: state.frames,
      models: models.size
    })
  };
  if (!hostAvailable()) {
    fail(new Error("The Pokédex stage has to run inside the app: the ColoHost bridge is missing."));
    return;
  }
  let probe = null;
  try {
    probe = openDisc();
  } catch (error) {
    fail(error);
    return;
  }
  if (!probe) {
    fail(new Error("No disc image is chosen yet. Pick one on the Play screen, then come back to the Pokédex."));
    return;
  }
  probe.close();
  const query = readQuery();
  setStatus("Reading your disc…", { busy: true });
  requestAnimationFrame(() => {
    try {
      state.dex = import_pokedex.default.create();
      state.species = state.dex.list(DISC_PATH);
      state.byNational = new Map(state.species.map((entry) => [entry.national, entry]));
      $("pokedex-summary").textContent = `${state.species.length} Pokémon on this disc.`;
      setStatus("");
      post({ type: "ready" });
      post({
        type: "list",
        entries: state.species.map((entry) => ({
          national: entry.national,
          name: entry.name,
          types: entry.types,
          status: entry.status ? entry.status.kind : null
        }))
      });
      log(`Pokedex: ${state.species.length} Pokémon read from the disc.`);
      const initial = query.national || firstWithModel();
      if (initial) select(initial, query.form);
    } catch (error) {
      fail(error);
    }
  });
}
boot();
