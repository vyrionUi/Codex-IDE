local logs, guis, services = {}, {}, {}
local function text(...)
  local t = {}
  for i = 1, select("#", ...) do t[i] = tostring((select(i, ...))) end
  return table.concat(t, " ")
end
function print(...) if #logs < 50 then table.insert(logs, text(...)) end end
warn = print
local function value(kind, t, mt) t.__kind = kind return setmetatable(t, mt) end
local realTypeof = typeof
function typeof(v) if type(v) == "table" and rawget(v, "__kind") then return v.__kind end return realTypeof(v) end

UDim = { new = function(s, o) return value("UDim", { Scale = s or 0, Offset = o or 0 }) end }
local u2 = {}
local function udim2(a, b, c, d) return value("UDim2", { X = UDim.new(a, b), Y = UDim.new(c, d) }, u2) end
u2.__add = function(a, b) return udim2(a.X.Scale + b.X.Scale, a.X.Offset + b.X.Offset, a.Y.Scale + b.Y.Scale, a.Y.Offset + b.Y.Offset) end
u2.__sub = function(a, b) return udim2(a.X.Scale - b.X.Scale, a.X.Offset - b.X.Offset, a.Y.Scale - b.Y.Scale, a.Y.Offset - b.Y.Offset) end
UDim2 = { new = udim2, fromScale = function(x, y) return udim2(x, 0, y, 0) end, fromOffset = function(x, y) return udim2(0, x, 0, y) end }
local v2 = {}
Vector2 = { new = function(x, y) return value("Vector2", { X = x or 0, Y = y or 0 }, v2) end }
v2.__add = function(a, b) return Vector2.new(a.X + b.X, a.Y + b.Y) end
v2.__sub = function(a, b) return Vector2.new(a.X - b.X, a.Y - b.Y) end
local function rgb(r, g, b) return value("Color3", { R = r / 255, G = g / 255, B = b / 255 }) end
Color3 = { fromRGB = rgb, new = function(r, g, b) return rgb((r or 0) * 255, (g or 0) * 255, (b or 0) * 255) end,
  fromHex = function(h) h = h:gsub("#", "") return rgb(tonumber(h:sub(1, 2), 16), tonumber(h:sub(3, 4), 16), tonumber(h:sub(5, 6), 16)) end }
TweenInfo = { new = function() return {} end }
Enum = setmetatable({}, { __index = function(_, group)
  local g = setmetatable({}, { __index = function(t, name) local item = { Name = name } rawset(t, name, item) return item end })
  rawset(Enum, group, g) return g
end })

local function signal()
  local function connect() return { Disconnect = function() end } end
  return { Connect = connect, Once = connect, Wait = function() end }
end
local events = {}
for n in string.gmatch("MouseButton1Click MouseButton1Down MouseButton1Up Activated MouseEnter MouseLeave InputBegan InputChanged InputEnded FocusLost Focused Changed ChildAdded CharacterAdded Heartbeat RenderStepped Completed Idled", "%S+") do events[n] = true end

local methods, meta = {}, {}
local function new(class, parent)
  local o = setmetatable({ __kind = "Instance", ClassName = class, props = { Name = class }, children = {} }, meta)
  if class == "ScreenGui" then table.insert(guis, o) end
  if parent then o.Parent = parent end
  return o
end
Instance = { new = new }
meta.__index = function(o, k)
  if methods[k] then return methods[k] end
  local v = o.props[k]
  if v ~= nil then return v end
  if k == "Parent" then return nil end
  if events[k] then local s = signal() o.props[k] = s return s end
  local child = methods.FindFirstChild(o, k)
  if child then return child end
  if k == "AbsoluteSize" then return Vector2.new(100, 100) end
  if k == "AbsolutePosition" then return Vector2.new(0, 0) end
  if k == "Position" or k == "Size" then return udim2() end
  if k == "Text" then return "" end
  if k == "Visible" or k == "Enabled" then return true end
  return nil
end
meta.__newindex = function(o, k, v)
  if k == "Parent" then
    local old = o.props.Parent
    if old then local i = table.find(old.children, o) if i then table.remove(old.children, i) end end
    if v then table.insert(v.children, o) end
  end
  o.props[k] = v
end
function methods.FindFirstChild(o, name) for _, c in o.children do if c.props.Name == name then return c end end return nil end
function methods.WaitForChild(o, name) local c = methods.FindFirstChild(o, name) if not c then c = new("Folder", o) c.Name = name end return c end
function methods.FindFirstChildOfClass(o, class) for _, c in o.children do if c.ClassName == class then return c end end return nil end
function methods.GetChildren(o) return table.clone(o.children) end
function methods.GetDescendants(o) local all = {} for _, c in o.children do table.insert(all, c) for _, d in methods.GetDescendants(c) do table.insert(all, d) end end return all end
function methods.Destroy(o) o.Parent = nil end
function methods.IsA(o, class) return o.ClassName == class end
function methods.GetPropertyChangedSignal() return signal() end
function methods.TweenPosition(o, p) o.Position = p end
function methods.TweenSize(o, s) o.Size = s end
function methods.Create(_, target, _, goal) return { Play = function() for k, v in goal do target[k] = v end end, Cancel = function() end, Completed = signal() } end
function methods.GetService(_, name)
  if not services[name] then services[name] = new(name) end
  return services[name]
end
function methods.HttpGet() error("las librerías externas (HttpGet) todavía no se pueden previsualizar", 0) end
game = new("DataModel")
workspace = new("Workspace")
local player = new("Player")
new("PlayerGui", player).Name = "PlayerGui"
methods.GetService(nil, "Players").LocalPlayer = player
local hidden = new("Folder")
function gethui() return hidden end
local function call(f, ...) local ok, e = pcall(f, ...) if not ok then print(e) end end
task = { wait = function() return 0 end, spawn = call, defer = call, delay = function() end }
wait, spawn, delay = task.wait, task.spawn, task.delay

local function str(s)
  return '"' .. string.gsub(tostring(s), '[%c"\\]', function(c) return string.format("\\u%04x", string.byte(c)) end) .. '"'
end
local function json(v)
  if type(v) == "string" then return str(v) end
  if type(v) ~= "table" then return tostring(v) end
  local out = {}
  if #v > 0 then
    for i, x in v do out[i] = json(x) end
    return "[" .. table.concat(out, ",") .. "]"
  end
  for k, x in v do table.insert(out, str(k) .. ":" .. json(x)) end
  return "{" .. table.concat(out, ",") .. "}"
end
local function node(o)
  local n = { c = o.ClassName }
  for k, v in o.props do
    local t = typeof(v)
    if k == "Parent" then continue
    elseif t == "UDim2" then n[k] = { v.X.Scale, v.X.Offset, v.Y.Scale, v.Y.Offset }
    elseif t == "UDim" then n[k] = { v.Scale, v.Offset }
    elseif t == "Color3" then n[k] = string.format("rgb(%d,%d,%d)", v.R * 255, v.G * 255, v.B * 255)
    elseif t == "Vector2" then n[k] = { v.X, v.Y }
    elseif t == "string" or t == "boolean" or (t == "number" and v == v and math.abs(v) < math.huge) then n[k] = v
    elseif t == "table" and v.Name and not v.Connect then n[k] = v.Name end
  end
  local children = {}
  for i, c in o.children do children[i] = node(c) end
  if #children > 0 then n.ch = children end
  return n
end
function __dump(err)
  local tree = {}
  for _, g in guis do if g.props.Parent and g.Enabled then table.insert(tree, node(g)) end end
  return json({ tree = tree, logs = logs, error = err })
end
