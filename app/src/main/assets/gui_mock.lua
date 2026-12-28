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
function methods.HttpGet(_, url)
  local u = string.lower(tostring(url))
  if string.find(u, "rayfield", 1, true) or string.find(u, "vyrion", 1, true) then return url end
  error("esta librería externa todavía no se puede previsualizar", 0)
end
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

-- Imitación visual de Rayfield (no se descarga la librería real).
local white, grey = rgb(240, 240, 240), rgb(160, 160, 160)
local function make(class, parent, props)
  local o = new(class, parent)
  for k, v in props do o[k] = v end
  return o
end
local function box(parent, x, y, size, color, radius)
  local f = make("Frame", parent, { Position = udim2(0, x, 0, y), Size = size, BackgroundColor3 = color })
  if radius then make("UICorner", f, { CornerRadius = UDim.new(0, radius) }) end
  return f
end
local function label(parent, content, position, size, extra)
  local t = make("TextLabel", parent, { Text = tostring(content or ""), Position = position, Size = size,
    BackgroundTransparency = 1, TextColor3 = white, TextSize = 13, TextXAlignment = "Left" })
  for k, v in extra or {} do t[k] = v end
  return t
end
local function lenient(t)
  return setmetatable(t, { __index = function() return function() end end })
end
local function row(page, name, height)
  local f = box(page, 0, 0, udim2(1, 0, 0, height or 37), rgb(35, 35, 35), 6)
  make("UIStroke", f, { Color = rgb(50, 50, 50), Thickness = 1 })
  local title = label(f, name, udim2(0, 10, 0, 0), udim2(0.6, 0, 0, 36))
  return f, title
end
local function right(parent, content)
  return label(parent, content, udim2(0.5, -10, 0, 0), udim2(0.5, 0, 0, 36), { TextXAlignment = "Right", TextColor3 = grey })
end

local function makeTab(page)
  local Tab = {}
  function Tab:CreateSection(name)
    local t = label(page, name, udim2(), udim2(1, 0, 0, 18), { TextColor3 = grey, TextSize = 12 })
    return lenient({ Set = function(_, v) t.Text = tostring(v) end })
  end
  function Tab:CreateDivider() box(page, 0, 0, udim2(1, 0, 0, 2), rgb(60, 60, 60)) return lenient({}) end
  function Tab:CreateLabel(name)
    local _, t = row(page, name)
    t.Size = udim2(1, -20, 0, 36)
    return lenient({ Set = function(_, v) t.Text = tostring(v) end })
  end
  function Tab:CreateParagraph(c)
    local f, t = row(page, c.Title, 62)
    t.Size = udim2(1, -20, 0, 26)
    local body = label(f, c.Content, udim2(0, 10, 0, 24), udim2(1, -20, 0, 34), { TextColor3 = grey, TextSize = 12 })
    return lenient({ Set = function(_, v) t.Text = v.Title body.Text = v.Content end })
  end
  function Tab:CreateButton(c)
    local f, t = row(page, c.Name)
    right(f, "›")
    return lenient({ Set = function(_, v) t.Text = tostring(v) end })
  end
  function Tab:CreateToggle(c)
    local f = row(page, c.Name)
    local track = box(f, 0, 0, udim2(0, 44, 0, 20), rgb(30, 30, 30), 10)
    track.Position = udim2(1, -54, 0, 8)
    make("UIStroke", track, { Color = rgb(70, 70, 70), Thickness = 1 })
    local knob = box(track, 2, 2, udim2(0, 16, 0, 16), rgb(100, 100, 100), 8)
    f.Kind = "toggle"
    local function set(_, on)
      f.On = not not on
      knob.Position = udim2(0, on and 26 or 2, 0, 2)
      knob.BackgroundColor3 = on and rgb(0, 146, 214) or rgb(100, 100, 100)
    end
    set(nil, c.CurrentValue)
    return lenient({ CurrentValue = c.CurrentValue, Set = set })
  end
  function Tab:CreateSlider(c)
    local f = row(page, c.Name)
    local bar = box(f, 0, 0, udim2(0.5, -9, 0, 29), rgb(33, 52, 68), 15)
    bar.Position = udim2(0.5, 0, 0, 4)
    bar.ClipsDescendants = true
    make("UIStroke", bar, { Color = rgb(50, 110, 160), Thickness = 1 })
    local fill = box(bar, 0, 0, udim2(0, 0, 1, 0), rgb(50, 138, 220), 15)
    local value = label(bar, "", udim2(0, 18, 0, 0), udim2(1, -18, 1, 0))
    local low, high = c.Range[1], c.Range[2]
    f.Kind, f.Min, f.Max, f.Step, f.Suffix = "slider", low, high, c.Increment or 1, c.Suffix or ""
    local function set(_, v)
      f.Value = v
      value.Text = tostring(v) .. " " .. (c.Suffix or "")
      fill.Size = udim2(math.clamp((v - low) / math.max(high - low, 1e-9), 0, 1), 0, 1, 0)
    end
    set(nil, c.CurrentValue or low)
    return lenient({ CurrentValue = c.CurrentValue, Set = set })
  end
  function Tab:CreateDropdown(c)
    local f = row(page, c.Name)
    local value = right(f, "")
    f.Kind, f.Multi = "dropdown", not not c.MultipleOptions
    local function refresh(_, list) f.Options = table.concat(list or {}, "\n") end
    refresh(nil, c.Options)
    local function set(_, v)
      f.Current = type(v) == "table" and table.concat(v, "\n") or tostring(v or "")
      if type(v) == "table" then v = table.concat(v, ", ") end
      value.Text = tostring(v or "") .. "   ⌄"
    end
    set(nil, c.CurrentOption)
    return lenient({ CurrentOption = c.CurrentOption, Set = set, Refresh = refresh })
  end
  function Tab:CreateInput(c)
    local f = row(page, c.Name)
    local field = box(f, 0, 0, udim2(0.4, 0, 0, 24), rgb(25, 25, 25), 5)
    field.Position = udim2(0.6, -8, 0, 6)
    label(field, c.CurrentValue ~= nil and c.CurrentValue ~= "" and c.CurrentValue or c.PlaceholderText,
      udim2(0, 6, 0, 0), udim2(1, -12, 1, 0), { TextColor3 = grey, TextSize = 12 })
    return lenient({})
  end
  function Tab:CreateKeybind(c) local f = row(page, c.Name) right(f, c.CurrentKeybind) return lenient({}) end
  function Tab:CreateColorPicker(c)
    local f = row(page, c.Name)
    local swatch = box(f, 0, 0, udim2(0, 30, 0, 20), c.Color or white, 4)
    swatch.Position = udim2(1, -40, 0, 8)
    return lenient({})
  end
  return lenient(Tab)
end

local Rayfield = lenient({ Flags = {} })
function Rayfield:CreateWindow(config)
  local gui = new("ScreenGui", hidden)
  local main = box(gui, 0, 0, udim2(0, 500, 0, 260), rgb(25, 25, 25), 10)
  main.AnchorPoint = Vector2.new(0.5, 0.5)
  main.Position = udim2(0.5, 0, 0.5, 0)
  label(main, config.Name, udim2(0, 14, 0, 0), udim2(1, -50, 0, 38), { TextSize = 15 })
  box(main, 0, 41, udim2(1, 0, 0, 1), rgb(55, 55, 55))
  label(main, "✕", udim2(1, -34, 0, 0), udim2(0, 30, 0, 38), { Closer = true })
  local bar = box(main, 16, 49, udim2(1, -32, 0, 28), white)
  bar.BackgroundTransparency = 1
  make("UIListLayout", bar, { FillDirection = "Horizontal", Padding = UDim.new(0, 6) })
  local count = 0
  local Window = {}
  function Window:CreateTab(name)
    count += 1
    local button = make("TextButton", bar, { Text = tostring(name), Size = udim2(0, 30 + 7 * #tostring(name), 1, 0), TextSize = 12,
      TextColor3 = white, BackgroundColor3 = rgb(70, 70, 70), TabButton = count })
    make("UICorner", button, { CornerRadius = UDim.new(1, 0) })
    local page = box(main, 16, 85, udim2(1, -32, 1, -91), white)
    page.BackgroundTransparency = 1
    page.Page = count
    page.Scroll = true
    make("UIListLayout", page, { Padding = UDim.new(0, 4) })
    return makeTab(page)
  end
  return lenient(Window)
end
-- Imitación visual de VyrionUI: reutiliza los controles anteriores con sus nombres y opciones.
local VyrionUI = lenient({ Flags = {} })
local function adapt(source)
  local o = {}
  if type(source) == "table" then for k, v in source do o[k] = v end else o.Name = source end
  o.Name = o.Name or o.Title or o.Text
  o.Range = o.Range or { o.Min or 0, o.Max or 100 }
  o.Increment = o.Increment or o.Step
  if o.CurrentValue == nil then o.CurrentValue = o.Default end
  if o.CurrentValue == nil then o.CurrentValue = o.Value end
  o.CurrentOption = o.CurrentOption or o.Default or o.Value
  o.Options = o.Options or o.Values
  if o.MultipleOptions == nil then o.MultipleOptions = o.Multi end
  o.Content = o.Content or o.Desc or o.Description
  return o
end
local function vyrionTab(inner)
  local Tab = {}
  local function alias(name, fn)
    Tab[name] = fn
    Tab["Create" .. name] = fn
  end
  for _, name in { "Toggle", "Slider", "Dropdown", "Button", "Input", "Paragraph", "ColorPicker" } do
    alias(name, function(_, opts) return inner["Create" .. name](inner, adapt(opts)) end)
  end
  alias("Keybind", function(_, opts)
    local o = adapt(opts)
    local key = o.CurrentKeybind or o.CurrentValue
    o.CurrentKeybind = type(key) == "table" and key.Name or key
    return inner:CreateKeybind(o)
  end)
  alias("Section", function(_, v) return inner:CreateSection(adapt(v).Name) end)
  alias("Label", function(_, v) return inner:CreateLabel(adapt(v).Name) end)
  alias("Divider", function() return inner:CreateDivider() end)
  for _, name in { "Stepper", "Progress" } do
    alias(name, function(_, opts)
      local o = adapt(opts)
      return inner:CreateLabel(tostring(o.Name) .. ": " .. tostring(o.CurrentValue or 0))
    end)
  end
  return lenient(Tab)
end
function VyrionUI.CreateWindow(_, opts)
  local window = Rayfield:CreateWindow({ Name = adapt(opts).Name or "VyrionUI" })
  guis[#guis].Vyrion = true
  local Window = {}
  function Window:Tab(o) return vyrionTab(window:CreateTab(adapt(o).Name or "Tab")) end
  Window.CreateTab = Window.Tab
  return lenient(Window)
end
VyrionUI.Window = VyrionUI.CreateWindow

function loadstring(source)
  if string.find(string.lower(tostring(source)), "vyrion", 1, true) then
    return function() return VyrionUI end
  end
  if string.find(string.lower(tostring(source)), "rayfield", 1, true) then
    return function() return Rayfield end
  end
  return nil, "loadstring no está disponible en la vista previa"
end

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
-- Colores del tema Vyrion en lugar de los de Rayfield.
local vyrionColors = {
  ["rgb(25,25,25)"] = "rgb(12,14,12)", ["rgb(35,35,35)"] = "rgb(16,20,17)", ["rgb(50,50,50)"] = "rgb(28,44,31)",
  ["rgb(55,55,55)"] = "rgb(28,44,31)", ["rgb(70,70,70)"] = "rgb(32,44,34)", ["rgb(60,60,60)"] = "rgb(32,44,34)",
  ["rgb(50,110,160)"] = "rgb(50,105,65)", ["rgb(33,52,68)"] = "rgb(12,28,18)", ["rgb(50,138,220)"] = "rgb(30,140,95)",
  ["rgb(0,146,214)"] = "rgb(50,230,150)", ["rgb(240,240,240)"] = "rgb(235,248,238)", ["rgb(160,160,160)"] = "rgb(115,145,125)",
}
local function node(o, vyrion)
  vyrion = vyrion or o.props.Vyrion
  local n = { c = o.ClassName }
  for k, v in o.props do
    local t = typeof(v)
    if k == "Parent" then continue
    elseif t == "UDim2" then n[k] = { v.X.Scale, v.X.Offset, v.Y.Scale, v.Y.Offset }
    elseif t == "UDim" then n[k] = { v.Scale, v.Offset }
    elseif t == "Color3" then
      local c = string.format("rgb(%d,%d,%d)", v.R * 255, v.G * 255, v.B * 255)
      n[k] = vyrion and vyrionColors[c] or c
    elseif t == "Vector2" then n[k] = { v.X, v.Y }
    elseif t == "string" or t == "boolean" or (t == "number" and v == v and math.abs(v) < math.huge) then n[k] = v
    elseif t == "table" and v.Name and not v.Connect then n[k] = v.Name end
  end
  local children = {}
  for i, c in o.children do children[i] = node(c, vyrion) end
  if #children > 0 then n.ch = children end
  return n
end
function __dump(err)
  local tree = {}
  for _, g in guis do if g.props.Parent and g.Enabled then table.insert(tree, node(g)) end end
  return json({ tree = tree, logs = logs, error = err })
end
